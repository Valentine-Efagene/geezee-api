import {
  Body,
  Controller,
  HttpCode,
  Logger,
  Post,
  UnauthorizedException,
} from '@nestjs/common';
import { ApiOperation, ApiSecurity, ApiTags } from '@nestjs/swagger';
import { Public, TokenService } from '@nestjs/authentication';
import {
  hours,
  minutes,
  SkipThrottle,
  Throttle,
} from '@nestjs/throttler';
import { UsersService } from '../users/users.service.js';
import {
  confirmEmailSchema,
  emailOnlySchema,
  refreshTokenSchema,
  resetPasswordSchema,
  signInSchema,
  signUpSchema,
  type ConfirmEmailDto,
  type EmailOnlyDto,
  type RefreshTokenDto,
  type ResetPasswordDto,
  type SignInDto,
  type SignUpDto,
} from './auth.schemas.js';
import { AuthError } from './auth.types.js';
import { CredentialsService } from './credentials.service.js';
import { EmailAuthService } from './email-auth.service.js';

@ApiTags('auth')
@Public()
@ApiSecurity({})
@Controller('auth')
export class AuthController {
  private readonly logger = new Logger(AuthController.name);

  constructor(
    private readonly credentials: CredentialsService,
    private readonly emailAuth: EmailAuthService,
    private readonly tokens: TokenService,
    private readonly users: UsersService,
  ) {}

  @SkipThrottle({ account: true })
  @Throttle({ default: { limit: 10, ttl: hours(1) } })
  @Post('sign-up')
  @ApiOperation({ summary: 'Create account' })
  async signUp(@Body({ schema: signUpSchema }) body: SignUpDto) {
    const { user, needsConfirmation } = await this.credentials.register(body);

    if (needsConfirmation) {
      await this.emailAuth.startEmailVerification(user, user.email);
      return { needsConfirmation: true };
    }

    const pair = await this.tokens.issue(user.id, {
      method: 'password',
      claims: { amr: ['pwd'] },
    });
    return {
      needsConfirmation: false,
      tokens: this.emailAuth.wrapTokens(user, pair),
    };
  }

  @Throttle({
    default: { limit: 30, ttl: minutes(15) },
    account: { limit: 5, ttl: minutes(15) },
  })
  @Post('token')
  @HttpCode(200)
  @ApiOperation({ summary: 'Sign in' })
  async token(@Body({ schema: signInSchema }) body: SignInDto) {
    try {
      const user = await this.credentials.verify(body.email, body.password);
      if (!user) {
        this.logger.warn('Sign-in failed', { email: body.email });
        throw new UnauthorizedException('Invalid email or password');
      }
      const pair = await this.tokens.issue(user.id, {
        method: 'password',
        claims: { amr: ['pwd'] },
      });
      return this.emailAuth.wrapTokens(user, pair);
    } catch (err) {
      if (err instanceof AuthError) {
        throw new UnauthorizedException({
          message: err.message,
          code: err.code,
        });
      }
      throw err;
    }
  }

  @Post('token/refresh')
  @HttpCode(200)
  async refresh(@Body({ schema: refreshTokenSchema }) body: RefreshTokenDto) {
    const pair = await this.tokens.refresh(body.refreshToken);
    const userId = subFromAccessToken(pair.accessToken);
    if (!userId) return pair;
    const user = await this.users.findById(userId);
    if (!user) return pair;
    return this.emailAuth.wrapTokens(user, pair);
  }

  @Post('token/revoke')
  @HttpCode(204)
  async revoke(@Body({ schema: refreshTokenSchema }) body: RefreshTokenDto) {
    await this.tokens.revoke(body.refreshToken);
  }

  @Post('confirm-email')
  @HttpCode(200)
  async confirmEmail(@Body({ schema: confirmEmailSchema }) body: ConfirmEmailDto) {
    return this.emailAuth.confirmEmail(body.email, body.code);
  }

  @Post('resend-confirmation')
  @HttpCode(200)
  async resendConfirmation(@Body({ schema: emailOnlySchema }) body: EmailOnlyDto) {
    await this.emailAuth.resendConfirmation(body.email);
    return { ok: true };
  }

  @Post('forgot-password')
  @HttpCode(200)
  async forgotPassword(@Body({ schema: emailOnlySchema }) body: EmailOnlyDto) {
    await this.emailAuth.forgotPassword(body.email);
    return { ok: true };
  }

  @Post('reset-password')
  @HttpCode(200)
  async resetPassword(@Body({ schema: resetPasswordSchema }) body: ResetPasswordDto) {
    await this.emailAuth.resetPassword(
      body.email,
      body.code,
      body.password,
    );
    return { ok: true };
  }
}

function subFromAccessToken(accessToken: string): string | undefined {
  try {
    const payload = JSON.parse(
      Buffer.from(accessToken.split('.')[1] ?? '', 'base64url').toString(
        'utf8',
      ),
    ) as { sub?: string };
    return typeof payload.sub === 'string' ? payload.sub : undefined;
  } catch {
    return undefined;
  }
}