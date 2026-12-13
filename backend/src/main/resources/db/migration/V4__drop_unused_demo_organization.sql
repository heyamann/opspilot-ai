-- V3 unconditionally inserted a placeholder organization to backfill pre-organization
-- rows. On a fresh production database (demo seed disabled) nothing needed backfilling,
-- so that placeholder left a demo artifact behind - contradicting the documented
-- guarantee that production schemas contain no demonstration data.
--
-- This migration removes the placeholder only when nothing references it. Databases
-- that were seeded (users/services attached to it) keep the organization unchanged.
DELETE FROM organizations organization
WHERE organization.slug = 'opspilot-demo'
  AND NOT EXISTS (
      SELECT 1 FROM users user_account WHERE user_account.organization_id = organization.id
  )
  AND NOT EXISTS (
      SELECT 1 FROM services service WHERE service.organization_id = organization.id
  );
