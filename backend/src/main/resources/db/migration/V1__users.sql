-- Operators, supervisors and admins. The operator recorded on a test always
-- comes from the logged-in user's id (decision 5), never from a form field.

CREATE TABLE users (
    id            uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    username      text        NOT NULL UNIQUE
                              CHECK (username ~ '^[a-z0-9._-]{3,40}$'),
    full_name     text        NOT NULL,
    badge_no      text        UNIQUE,           -- officer ID, optional
    password_hash text        NOT NULL,         -- BCrypt (Step 2), never the password
    role          text        NOT NULL
                              CHECK (role IN ('OPERATOR', 'SUPERVISOR', 'ADMIN')),
    enabled       boolean     NOT NULL DEFAULT true,
    created_at    timestamptz NOT NULL DEFAULT now()
);

-- The app may read, add, and change a few fields (reset password, change role,
-- disable). It may NOT change id/username/created_at, and may never DELETE:
-- an account that signed records must stay, so it gets disabled instead.
GRANT SELECT, INSERT ON users TO ${app_user};
GRANT UPDATE (full_name, badge_no, password_hash, role, enabled) ON users TO ${app_user};
