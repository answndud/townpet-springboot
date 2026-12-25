-- Local development only: the plaintext of this hash is public in this repository.
-- Never apply it to a deployed database; only scripts/seed-local-demo.sh uses it.
-- Keep the moderator credential reproducible without changing an applied Flyway migration.
UPDATE identity_credential
SET password_hash = '$2a$12$8BUhBJsoI/6RnbSYgip/aekAWA1Th6zu0mzAKtLi0rNlkCFJutqOy',
    role = 'MODERATOR',
    enabled = TRUE
WHERE email = 'demo-moderator@townpet.local';
