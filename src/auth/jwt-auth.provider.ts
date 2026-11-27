import { Injectable } from '@nestjs/common';
import {
  AuthenticationRegistry,
  JwtBearerProvider,
  type JwtClaims,
} from '@nestjs/authentication';
import { UsersService } from '../users/users.service.js';
import { toSessionUser, type SessionUser } from './session-user.js';

@Injectable()
export class JwtAuth extends JwtBearerProvider<SessionUser> {
  constructor(
    private readonly users: UsersService,
    registry: AuthenticationRegistry,
  ) {
    super({ realm: 'geezee' });
    registry.registerProvider(this);
  }

  async validate(claims: JwtClaims): Promise<SessionUser | null> {
    const sub = claims.sub;
    if (!sub) return null;
    const row = await this.users.findById(sub);
    if (!row) return null;
    return toSessionUser(row);
  }
}