import type { User } from '../db/schema.js';

/** User shape attached to `request.user` after JWT validation. */
export type SessionUser = {
  id: string;
  email: string;
  name: string | null;
  role: User['role'];
  createdAt: Date;
};

export function toSessionUser(row: User): SessionUser {
  return {
    id: row.id,
    email: row.email,
    name: row.name,
    role: row.role,
    createdAt: row.createdAt,
  };
}

declare module '@nestjs/authentication' {
  interface AuthenticationTypes {
    user: SessionUser;
  }
}