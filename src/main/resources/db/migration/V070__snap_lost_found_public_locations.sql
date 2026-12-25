-- Public locations were stored as submitted. Snap them to the 0.0025 degree grid (about 250 m)
-- that new rows use. exact_location is left untouched.
UPDATE lost_found_alert
SET approx_location = ST_SetSRID(
    ST_MakePoint(
        round(ST_X(approx_location::geometry) * 400) / 400,
        round(ST_Y(approx_location::geometry) * 400) / 400
    ),
    4326
)::geography;

UPDATE lost_found_sighting_report
SET approx_location = ST_SetSRID(
    ST_MakePoint(
        round(ST_X(approx_location::geometry) * 400) / 400,
        round(ST_Y(approx_location::geometry) * 400) / 400
    ),
    4326
)::geography;
