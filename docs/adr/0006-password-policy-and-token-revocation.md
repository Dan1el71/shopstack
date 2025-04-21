# 0006 — Strong passwords and revocable access tokens

- Status: accepted
- Date: 2026-11-25

## Context

Registration accepted four-character passwords with no complexity check, and the
access token was a stateless JWT that remained valid until its 15-minute expiry.
Logging out revoked refresh tokens only. A compromised session therefore survived
logout, a password change or an administrative role/status change for the rest of
the token lifetime.

## Decision

1. Every password created or changed by a user must have 12–255 characters and
   contain at least one uppercase letter, one lowercase letter, one digit and
   one non-alphanumeric symbol. The rule lives in `PasswordPolicy` and is applied
   by `RegisterDTO` and `ChangePasswordDTO`; the storefront shows the same hint
   but the server is authoritative.
2. `users` has a monotonic `token_version`. Every access token carries the
   version that was current when it was issued (`tv`) and a unique `jti`.
   `JwtAuthFilter` loads the account and rejects the token when `tv` does not
   match, when the account is `DISABLED`, or when the user no longer exists.
3. Logout, password change and administrative role/status changes call
   `TokenRevocationService`, which increments the version and revokes all refresh
   tokens. The client must sign in again.
4. `PUT /api/user/{username}/password` requires the current password, so a stolen
   access token alone cannot lock the owner out. `PUT /api/admin/users/{id}/role`
   and `/status` are `ADMIN`-only.
5. Nginx repeats its security headers inside `/api/auth/` and the storefront
   asset location. A location-level `add_header` disables inheritance, and login
   responses must keep CSP/HSTS/frame/referrer/permissions. A unit test parses
   both Nginx files and fails if a location that sets `Cache-Control` loses the
   security set.

## Consequences

- Revocation is immediate for access tokens without a Redis dependency or a
  per-request blacklist lookup beyond the user row already needed by the filter.
- Every token-version bump signs the account out of all devices, including the
  session that requested the change.
- Disabled accounts cannot log in (`CustomUserDetailsService` marks them
  disabled) and their existing tokens are rejected by the filter.
- A future password-reset flow must reuse `PasswordPolicy` and
  `TokenRevocationService`; a reset that skips either is a regression.
