INSERT INTO item (name,category,unit)
SELECT '外购可颂基础面团','RAW','g' WHERE NOT EXISTS (SELECT 1 FROM item WHERE name='外购可颂基础面团' AND category='RAW');
INSERT INTO item (name,category,unit)
SELECT '曲奇预拌粉','RAW','g' WHERE NOT EXISTS (SELECT 1 FROM item WHERE name='曲奇预拌粉' AND category='RAW');
INSERT INTO item (name,category,unit)
SELECT '蛋液','RAW','g' WHERE NOT EXISTS (SELECT 1 FROM item WHERE name='蛋液' AND category='RAW');
INSERT INTO item (name,category,unit)
SELECT '可颂','FINISHED','件' WHERE NOT EXISTS (SELECT 1 FROM item WHERE name='可颂' AND category='FINISHED');
INSERT INTO item (name,category,unit)
SELECT '曲奇','FINISHED','件' WHERE NOT EXISTS (SELECT 1 FROM item WHERE name='曲奇' AND category='FINISHED');
