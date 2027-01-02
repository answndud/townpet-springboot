-- A lost animal is named like the animal boards name it, instead of "another animal".
ALTER TABLE lost_found_alert
    DROP CONSTRAINT lost_found_alert_animal_kind_ck,
    ADD CONSTRAINT lost_found_alert_animal_kind_ck CHECK (animal_kind IN (
        'DOG', 'CAT', 'BIRD', 'PARROT', 'TURTLE', 'LIZARD', 'SNAKE', 'AMPHIBIAN', 'REPTILE',
        'SMALL_ANIMAL', 'AQUARIUM_FISH', 'ARTHROPOD_INSECT', 'OTHER'));

-- Older posts get a kind only when their title names exactly one.
UPDATE lost_found_alert alert
SET animal_kind = named.kind
FROM (
    SELECT a.id, min(k.kind) AS kind
    FROM lost_found_alert a
    JOIN (VALUES
        ('DOG', '강아지|푸들|말티즈|시바|진돗개|비숑|리트리버'),
        ('CAT', '고양이'),
        ('PARROT', '앵무'),
        ('TURTLE', '거북'),
        ('LIZARD', '도마뱀'),
        ('SMALL_ANIMAL', '햄스터|토끼|고슴도치|기니피그|페럿')
    ) AS k (kind, words) ON a.title ~ k.words
    WHERE a.animal_kind = 'OTHER'
    GROUP BY a.id
    HAVING count(*) = 1
) named
WHERE alert.id = named.id;
