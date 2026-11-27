import {
  BadRequestException,
  Injectable,
  UnauthorizedException,
} from '@nestjs/common';
import {
  PasswordHasher,
  TokenService,
  type TokenPair,
} from '@nestjs/authentication';
import { randomInt } from 'node:crypto';
import type { User } from '../db/schema.js';
import { UsersService } from '../users/users.service.js';
import { hashOtp, verifyOtp, verifyPassword } from './password.js';
import type { AuthTokenResponse } from './auth.types.js';
import { TransactionalEmailService } from '../notifications/transactional-email.service.js';

const OTP_TTL_MS = 15 * 60 * 1000;
const OTP_EXPIRY_MINUTES = '15';

@Injectable()
export class EmailAuthService {
  constructor(
    private readonly users: UsersService,
    private readonly tokens: TokenService,
    private readonly passwordHasher: PasswordHasher,
    private readonly transactionalEmail: TransactionalEmailService,
  ) {}

  private get stage() {
    return process.env.STAGE ?? 'dev';
  }

  private logAuthCode(label: string, email: string, code: string) {
    if (process.env.AUTH_LOG_EMAIL_CODES === 'true' || this.stage !== 'prod') {
      console.info(`[auth] ${label} for ${email}: ${code}`);
    }
  }

  private generateOtp(): string {
    return String(randomInt(100_000, 1_000_000));
  }

  private async issueForUser(user: User): Promise<AuthTokenResponse> {
    const pair = await this.tokens.issue(user.id, {
      method: 'password',
      claims: { amr: ['pwd'] },
    });
    return this.wrapTokens(user, pair);
  }

  wrapTokens(user: User, pair: TokenPair): AuthTokenResponse {
    return {
      accessToken: pair.accessToken,
      refreshToken: pair.refreshToken,
      expiresIn: pair.expiresIn,
      user: {
        id: user.id,
        email: user.email,
        name: user.name,
        role: user.role,
      },
    };
  }

  async startEmailVerification(user: User, email: string): Promise<void> {
    const code = this.generateOtp();
    await this.users.setEmailVerificationCode(
      user.id,
      hashOtp(code),
      new Date(Date.now() + OTP_TTL_MS),
    );
    this.logAuthCode('email verification', email, code);
    this.transactionalEmail.sendTemplateSafe('email_verification', email, {
      greeting: user.name ? `Hello ${user.name},` : 'Hello,',
      code,
      expiryMinutes: OTP_EXPIRY_MINUTES,
    });
  }

  async confirmEmail(email: string, code: string): Promise<AuthTokenResponse> {
    const user = await this.users.findByEmail(email);
    if (!user) {
      throw new UnauthorizedException('Invalid confirmation code');
    }
    if (user.emailVerifiedAt) {
      return this.issueForUser(user);
    }
    const expires = user.emailVerificationExpiresAt;
    if (
      !expires ||
      expires.getTime() < Date.now() ||
      !verifyOtp(code, user.emailVerificationCodeHash)
    ) {
      throw new UnauthorizedException('Invalid or expired confirmation code');
    }
    await this.users.setEmailVerified(user.id);
    const refreshed = await this.users.findById(user.id);
    if (!refreshed) throw new Error('User not found');
    return this.issueForUser(refreshed);
  }

  async resendConfirmation(email: string): Promise<void> {
    const user = await this.users.findByEmail(email);
    if (!user || user.emailVerifiedAt) return;
    await this.startEmailVerification(user, email);
  }

  async forgotPassword(email: string): Promise<void> {
    const user = await this.users.findByEmail(email);
    if (!user) return;
    const code = this.generateOtp();
    await this.users.setPasswordResetCode(
      user.id,
      hashOtp(code),
      new Date(Date.now() + OTP_TTL_MS),
    );
    this.logAuthCode('password reset', email, code);
    this.transactionalEmail.sendTemplateSafe('password_reset', email, {
      greeting: user.name ? `Hello ${user.name},` : 'Hello,',
      code,
      expiryMinutes: OTP_EXPIRY_MINUTES,
    });
  }

  async resetPassword(
    email: string,
    code: string,
    newPassword: string,
  ): Promise<void> {
    const user = await this.users.findByEmail(email);
    if (!user) {
      throw new UnauthorizedException('Invalid reset code');
    }
    const expires = user.passwordResetExpiresAt;
    if (
      !expires ||
      expires.getTime() < Date.now() ||
      !verifyOtp(code, user.passwordResetCodeHash)
    ) {
      throw new UnauthorizedException('Invalid or expired reset code');
    }
    const passwordHash = await this.passwordHasher.hash(newPassword);
    await this.users.updatePasswordHash(user.id, passwordHash);
    await this.users.clearPasswordReset(user.id);
    await this.tokens.revokeAll(user.id);
  }

  async changePassword(
    userId: string,
    previousPassword: string,
    newPassword: string,
  ): Promise<void> {
    const user = await this.users.findById(userId);
    if (!user) {
      throw new UnauthorizedException('Current password is incorrect');
    }
    let valid = await this.passwordHasher.verify(
      previousPassword,
      user.passwordHash,
    );
    if (!valid && user.passwordHash.startsWith('scrypt:')) {
      valid = await verifyPassword(previousPassword, user.passwordHash);
    }
    if (!valid) {
      throw new UnauthorizedException('Current password is incorrect');
    }
    const passwordHash = await this.passwordHasher.hash(newPassword);
    await this.users.updatePasswordHash(user.id, passwordHash);
    await this.tokens.revokeAll(user.id);
  }
}