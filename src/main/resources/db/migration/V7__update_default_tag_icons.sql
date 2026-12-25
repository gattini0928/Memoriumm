UPDATE tags
SET icon = CASE name
    WHEN 'Amor' THEN '❤️'
    WHEN 'Outono' THEN '🍂'
    WHEN 'Música' THEN '🎵'
    WHEN 'Viagens' THEN '✈️'
    WHEN 'Noite' THEN '🌙'
    WHEN 'Fotografia' THEN '📷'
    WHEN 'Inverno' THEN '❄️'
    WHEN 'Cotidiano' THEN '☕'
    WHEN 'Girassol' THEN '🌻'
    ELSE icon
END
WHERE visibility = 'DEFAULT'
AND user_id IS NULL;