-- A review says what it is about. PRODUCT_REVIEW was the board for things people bought and stays that;
-- reviews of animal hospitals have a table of their own.
ALTER TABLE publication
    DROP CONSTRAINT publication_type_ck,
    ADD CONSTRAINT publication_type_ck CHECK (type IN (
        'FREE_BOARD', 'QA_QUESTION', 'PET_SHOWCASE',
        'PRODUCT_REVIEW', 'FOOD_REVIEW', 'PLACE_REVIEW', 'GROOMING_REVIEW'));
