-- Optional: posts written before this have none and stay in the full lists.
ALTER TABLE market_listing ADD COLUMN neighborhood_id UUID REFERENCES neighborhood (id);
ALTER TABLE gathering ADD COLUMN neighborhood_id UUID REFERENCES neighborhood (id);
ALTER TABLE care_request ADD COLUMN neighborhood_id UUID REFERENCES neighborhood (id);
