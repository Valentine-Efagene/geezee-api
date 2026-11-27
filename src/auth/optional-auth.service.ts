import { Injectable } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { JwtVerifier } from '@nestjs/authentication';
import type { Request } from 'express';
import type { Env } from '../config/env.schema.js';
import type { SessionUser } from './session-user.js';
import { JwtAuth } from './jwt-auth.provider.js';

@Injectable()
export class OptionalAuthService {
  private readonly verifier: JwtVerifier;

  constructor(
    config: ConfigService<Env, true>,
    private readonly jwtAuth: JwtAuth,
  ) {
    this.verifier = new JwtVerifier({
      key: config.get('JWT_SECRET', { infer: true }),
      issuer: 'geezee-api',
      audience: 'geezee-api',
    });
  }

  async userFromRequest(req: Request): Promise<SessionUser | null> {
    const header = req.headers.authorization;
    if (!header?.startsWith('Bearer ')) return null;
    const token = header.slice('Bearer '.length).trim();
    if (!token) return null;
    try {
      const claims = await this.verifier.verify(token);
      return this.jwtAuth.validate(claims);
    } catch {
      return null;
    }
  }
}