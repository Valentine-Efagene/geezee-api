import { Policy } from '@nestjs/authorization';
import type { SessionUser } from '../auth/session-user.js';

function isAdmin(user: SessionUser | null): boolean {
  return user?.role === 'admin';
}

@Policy()
export class CatalogAdminPolicy {
  manage(user: SessionUser | null): boolean {
    return isAdmin(user);
  }

  create(user: SessionUser | null): boolean {
    return isAdmin(user);
  }

  update(user: SessionUser | null): boolean {
    return isAdmin(user);
  }

  delete(user: SessionUser | null): boolean {
    return isAdmin(user);
  }
}