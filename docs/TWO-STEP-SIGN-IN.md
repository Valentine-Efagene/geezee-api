# Two-step sign-in: running it

- The owner must have it on. `AUTH_REQUIRE_ADMIN_SECOND_FACTOR=false` lifts that. Use it only while rolling out.
- The keys are encrypted with a key made from `JWT_SECRET`. Changing `JWT_SECRET` stops every authenticator app from working. Recovery codes still work.

## The owner is locked out

First try a recovery code: "Use a recovery code" on the sign-in page.

With no codes left, someone with database access can turn it off for that one account. Be sure who is asking first.

```sql
BEGIN;
DELETE FROM recovery_codes WHERE user_id = (SELECT id FROM users WHERE email = 'OWNER_EMAIL');
UPDATE users SET totp_secret = NULL, totp_enabled_at = NULL, totp_last_step = NULL,
    session_version = session_version + 1
WHERE email = 'OWNER_EMAIL';
COMMIT;
```

They then sign in with the password and are asked to set it up again.
