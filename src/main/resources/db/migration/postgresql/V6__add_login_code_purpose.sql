-- the same one time codes are now also used to start account linking.
-- a code made for one purpose must never work for the other, else a login code
-- seen in a redirect url could be used to link someone else's google account
ALTER TABLE login_codes ADD COLUMN purpose VARCHAR(20) NOT NULL DEFAULT 'LOGIN';
