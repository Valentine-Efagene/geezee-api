# Moving sign-in tokens to HttpOnly cookies

A plan only. Nothing here is built yet.

## Today

- The site keeps the access token (15 minutes) and the refresh token (30 days) in `localStorage`, under `geezee_auth` (`web/lib/auth.ts`).
- Any script that runs on the site can read both. A stolen refresh token works from anywhere until it is used twice, revoked, or expires.
- The API reads only the `Authorization` header, so other sites cannot act for a signed-in shopper. CSRF protection is off, and safe to leave off, for that reason alone.

## What changes

| | Now | After |
| --- | --- | --- |
| Refresh token | `localStorage` | `__Secure-geezee_refresh`: HttpOnly, Secure, SameSite=Lax, `Path=/auth`, 30 days |
| Access token | `localStorage` | `__Host-geezee_access`: HttpOnly, Secure, SameSite=Lax, `Path=/`, 15 minutes |
| Who is signed in | Read from the saved session | `GET /me`, with a small non-secret hint in `localStorage` so pages do not flash |

HttpOnly stops a script from copying the tokens. It does not stop a script from using them while the page is open, so the stricter Content-Security-Policy still matters.

## Needed first: one site

The cookies must be first-party. `web/README.md` gives the production API as `https://api.geezeehairs.com`, which is the same site as the shop, so that part should be in place. Check two things before starting:

- The live `NEXT_PUBLIC_API_URL` really is that address, not an `amazonaws.com` one. Browsers treat cookies from there as another site's, and Safari drops them.
- Any test or preview site has an API on its own domain too. A site on `amplifyapp.com` cannot use cookies from `api.geezeehairs.com`.

## Steps

Each step ships alone and can be undone alone.

1. Do the two checks above. Change nothing else.
2. API: accept the access token from the cookie when there is no `Authorization` header. Refuse any cookie-authenticated `POST`, `PUT`, `PATCH` or `DELETE` whose `Origin` is not on the allowed list. Webhooks carry no cookie and are not affected.
3. API: set the cookies on every endpoint that returns tokens, when the request asks for it with `X-Session: cookie`. Keep the tokens in the body for everyone else. Add `X-Session` to the allowed CORS headers in `WebConfig` and `serverless.yml`.
4. API: let `/auth/token/refresh` read the cookie, and have sign-out clear both cookies.
5. Web: send `credentials: "include"` and `X-Session: cookie`, and stop saving tokens. On first load, swap an existing `geezee_auth` session for cookies with one refresh, then delete it, so nobody is signed out.
6. After 30 days no old refresh token is left. Remove the swap and stop returning tokens in the body.

## Risks

| Risk | What to do |
| --- | --- |
| Other sites can now trigger requests with the shopper's cookie | The `Origin` check in step 2, plus SameSite=Lax. Both must be live before step 3. |
| `http://localhost:3000` is an allowed origin in production, with credentials | Remove it from `prod` in `serverless.yml` before step 3. Otherwise anything running on that port on a shopper's computer can act for them. |
| Another subdomain that gets taken over counts as the same site | Keep unused DNS records out. The `Origin` check still refuses it. |
| Two tabs refresh at once, and the API sees a reused token and ends the session | Keep the browser lock in `web/lib/auth.ts`. The swap in step 5 must run inside it. |
| Tabs no longer notice a sign-out through `localStorage` | Keep writing the non-secret hint, and listen for that. |
| The pages for tracking and paying without an account | They use the order's own token, not a session. Leave them as they are. |
| Local work on plain `http` | Secure cookies work on `localhost` in Chrome and Firefox, not in Safari. Use Chrome or Firefox. |
| Rolling back | Steps 2 to 4 only add to the API. Undoing step 5 signs people out once. |

## Tests to add

- A cookie-authenticated change from an unknown origin, or with no origin, is refused.
- The cookies have the right flags, and sign-out clears them.
- An old `localStorage` session moves over without a sign-in.
- Two tabs that refresh together both stay signed in.
