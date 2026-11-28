import { Inject, Injectable } from '@nestjs/common';
import { eq } from 'drizzle-orm';
import { randomUUID } from 'node:crypto';
import { DRIZZLE, type DrizzleDb } from '../db/db.module.js';
import { PgEnum, pgEnumCast } from '../db/pg-enum.js';
import { users, type User } from '../db/schema.js';

type UserRole = User['role'];

@Injectable()
export class UsersService {
  constructor(@Inject(DRIZZLE) private readonly db: DrizzleDb) {}

  async findById(id: string): Promise<User | undefined> {
    const [row] = await this.db
      .select()
      .from(users)
      .where(eq(users.id, id))
      .limit(1);
    return row;
  }

  async findByEmail(email: string): Promise<User | undefined> {
    const normalized = email.trim().toLowerCase();
    const [row] = await this.db
      .select()
      .from(users)
      .where(eq(users.email, normalized))
      .limit(1);
    return row;
  }

  resolveRoleForNewUser(email: string): UserRole {
    const admins = (process.env.ADMIN_EMAILS ?? '')
      .split(',')
      .map((e) => e.trim().toLowerCase())
      .filter(Boolean);
    if (admins.includes(email.trim().toLowerCase())) return 'admin';
    return 'user';
  }

  async createUser(input: {
    email: string;
    passwordHash: string;
    name?: string;
    emailVerifiedAt?: Date | null;
  }): Promise<User | null> {
    const now = new Date();
    const normalized = input.email.trim().toLowerCase();
    const id = randomUUID();
    const role = this.resolveRoleForNewUser(normalized);

    const [row] = await this.db
      .insert(users)
      .values({
        id,
        email: normalized,
        passwordHash: input.passwordHash,
        name: input.name?.trim() || null,
        role: pgEnumCast(PgEnum.userRole, role),
        emailVerifiedAt: input.emailVerifiedAt ?? null,
        updatedAt: now,
        createdAt: now,
      })
      .onConflictDoNothing({ target: users.email })
      .returning();

    return row ?? null;
  }

  async updatePasswordHash(userId: string, passwordHash: string): Promise<void> {
    await this.db
      .update(users)
      .set({ passwordHash, updatedAt: new Date() })
      .where(eq(users.id, userId));
  }

  async setEmailVerified(userId: string): Promise<void> {
    await this.db
      .update(users)
      .set({
        emailVerifiedAt: new Date(),
        emailVerificationCodeHash: null,
        emailVerificationExpiresAt: null,
        updatedAt: new Date(),
      })
      .where(eq(users.id, userId));
  }

  async setEmailVerificationCode(
    userId: string,
    codeHash: string,
    expiresAt: Date,
  ): Promise<void> {
    await this.db
      .update(users)
      .set({
        emailVerificationCodeHash: codeHash,
        emailVerificationExpiresAt: expiresAt,
        updatedAt: new Date(),
      })
      .where(eq(users.id, userId));
  }

  async setPasswordResetCode(
    userId: string,
    codeHash: string,
    expiresAt: Date,
  ): Promise<void> {
    await this.db
      .update(users)
      .set({
        passwordResetCodeHash: codeHash,
        passwordResetExpiresAt: expiresAt,
        updatedAt: new Date(),
      })
      .where(eq(users.id, userId));
  }

  async clearPasswordReset(userId: string): Promise<void> {
    await this.db
      .update(users)
      .set({
        passwordResetCodeHash: null,
        passwordResetExpiresAt: null,
        updatedAt: new Date(),
      })
      .where(eq(users.id, userId));
  }

}