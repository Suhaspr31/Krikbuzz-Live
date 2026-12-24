# Security Risk Register

Updated 24 December 2026. This is a repository/configuration review, not a penetration test or proof about an unobserved deployment.

| ID | Finding | Current control / evidence | Residual risk and action |
|---|---|---|---|
| SEC-01 | Old committed database values were development defaults, not production credentials. Earlier GitGuardian findings remain visible in Git history. | Current `application.yml` requires `DATABASE_USERNAME` and `DATABASE_PASSWORD`; Compose requires `POSTGRES_USER` and `POSTGRES_PASSWORD`. E2E uses generated per-run values. | If any old value was reused for a non-test service, rotate it there. For an existing local volume, connect with the current role and run PostgreSQL `\password <role>` interactively, then update ignored `.env` `POSTGRES_PASSWORD` and `DATABASE_PASSWORD`, and restart only the app. Do not delete the volume; changing Compose env alone does not rotate an existing role. |
| SEC-02 | A test JWT key was committed in the past. | Automated tests now generate an isolated key; production config requires `JWT_SECRET_BASE64`. No public deployment or use of the historical key was verified. | Any deployment that ever used the historical key must rotate to a newly generated signing key and invalidate existing tokens. The repo alone cannot prove whether an external deployment used it. |
| SEC-03 | A predictable E2E account password was committed in history. | Current fixture generates 32 bytes with Node crypto; the account is created only in a disposable no-volume E2E database. Browser trace capture is disabled. | Historical commit remains in public history. It is not a production credential by code path. No history rewriting is recommended for these non-production values; rotate any value reused elsewhere. |
| SEC-04 | Compose required-variable interpolation was classified as a generic password. | Current Compose uses `${POSTGRES_PASSWORD:?required}` with no password fallback. | This expression is configuration syntax, not a credential. Keep scanner output redacted and preserve the check. |
| SEC-05 | No public production deployment was verified. | No production manifests, public URL, monitoring or operational evidence are in the repo. | Do not advertise availability. Public HTTPS/WSS, persistence, secret injection, restart, recovery and Jan 31 service window remain blockers. |
| SEC-06 | GitHub secret scanning was not part of the original workflow. | CI now installs pinned Gitleaks 8.29.1 and runs a redacted scan of the checked-out source tree. Manual history/context review remains separate; this new job has not yet run on GitHub. | The scanner cannot prove credential revocation or deployment state. Review any match without printing its value. |

## History and rotation decision

The Git history includes development/test-only values in earlier commits. A history rewrite is not authorized and would not rotate an already-used credential. There is no evidence of an active production database/JWT deployment in this workspace. Treat any historical value as public if it was reused outside local/test scope, rotate it in that environment, and do not force-push.
