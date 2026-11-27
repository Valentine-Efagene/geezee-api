import {
  ConflictException,
  Injectable,
  UnauthorizedException,
} from '@nestjs/common';
import { PasswordHasher } from '@nestjs/authentication';
import type { User } from '../db/schema.js';
import { UsersService } from '../users/users.service.js';
import { AuthError } from './auth.types.js';
import { verifyPassword } from './password.js';

@Injectable()
export class CredentialsService {
  constructor(
    private readonly users: UsersService,
    private readonly passwordHasher: PasswordHasher,
  ) {}

  private requireEmailVerification(): boolean {
    return process.env.AUTH_REQUIRE_EMAIL_VERIFICATION === 'true';
  }

  async register(input: {
    email: string;
    password: string;
    givenName?: string;
    familyName?: string;
  }): Promise<{ user: User; needsConfirmation: boolean }> {
    const email = input.email.trim().toLowerCase();

    const name = [input.givenName, input.familyName]
      .filter(Boolean)
      .join(' ')
      .trim();

    const passwordHash = await this.passwordHasher.hash(input.password);
    const autoVerify = !this.requireEmailVerification();
    const user = await this.users.createUser({
      email,
      passwordHash,
      name: name || undefined,
      emailVerifiedAt: autoVerify ? new Date() : null,
    });
    if (!user) {
      throw new ConflictException('An account with this email already exists');
    }

    return { user, needsConfirmation: !autoVerify };
  }

  /** Returns the user when email and password are valid. */
  async verify(email: string, password: string): Promise<User | null> {
    const normalized = email.trim().toLowerCase();
    const found = await this.users.findByEmail(normalized);

    let valid = false;
    if (found) {
      valid = await this.passwordHasher.verify(password, found.passwordHash);
      if (!valid && found.passwordHash.startsWith('scrypt:')) {
        valid = await verifyPassword(password, found.passwordHash);
        if (valid) {
          const nextHash = await this.passwordHasher.hash(password);
          await this.users.updatePasswordHash(found.id, nextHash);
        }
      }
    } else {
      const dummy = await this.passwordHasher.hash(
        'geezee-timing-neutralizer',
      );
      await this.passwordHasher.verify(password, dummy);
    }

    if (!valid || !found) return null;

    if (this.requireEmailVerification() && !found.emailVerifiedAt) {
      throw new AuthError(
        'Your email is not confirmed yet. Enter the code we sent you, or resend a new code.',
        'EMAIL_NOT_VERIFIED',
      );
    }

    return found;
  }

  async verifyOrUnauthorized(email: string, password: string): Promise<User> {
    try {
      const user = await this.verify(email, password);
      if (!user) {
        throw new UnauthorizedException('Incorrect email or password');
      }
      return user;
    } catch (err) {
      if (err instanceof AuthError) throw err;
      throw err;
    }
  }
}