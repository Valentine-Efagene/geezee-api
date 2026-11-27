import { Policy } from '@nestjs/authorization';
import type { SessionUser } from '../auth/session-user.js';

@Policy()
export class MediaAdminPolicy {
  upload(user: SessionUser | null): boolean {
    return user?.role === 'admin';
  }
}