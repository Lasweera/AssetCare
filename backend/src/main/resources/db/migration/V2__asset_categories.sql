CREATE UNIQUE INDEX asset_category_name_unique
  ON asset_category (workspace_id, parent_id, lower(name)) NULLS NOT DISTINCT;

WITH defaults (parent, children) AS (VALUES
  ('Electronics', ARRAY['Mobile phones','Laptops','Desktop computers','Tablets','Televisions','Cameras','Printers','Networking equipment']),
  ('Home Appliances', ARRAY['Refrigerators','Washing machines','Air conditioners','Microwaves','Water heaters','Kitchen appliances']),
  ('Vehicles', ARRAY['Cars','Motorcycles','Vans','Commercial vehicles','Bicycles']),
  ('Furniture', ARRAY['Tables','Chairs','Beds','Cabinets','Office furniture']),
  ('Business Equipment', ARRAY['Machinery','Tools','POS equipment','Office equipment','Photography equipment','Medical equipment']),
  ('Other', ARRAY['Collectibles','Musical instruments','Sports equipment','Custom assets'])
), parents AS (
  INSERT INTO asset_category (name) SELECT parent FROM defaults RETURNING id, name
)
INSERT INTO asset_category (parent_id, name)
SELECT parents.id, unnest(defaults.children) FROM parents JOIN defaults ON defaults.parent = parents.name;
