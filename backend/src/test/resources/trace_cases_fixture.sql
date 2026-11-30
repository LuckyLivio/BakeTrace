-- 两个共同原料。A 对原料 B 有三条实际路径，其中两条来自同一张投料单的不同行。
INSERT INTO lot(id,item_id,lot_no,on_hand,status) VALUES
 (101,1,'RAW-B',10.125,'OPEN'), (102,4,'RAW-M',5,'OPEN'), (103,5,'RAW-X',8,'OPEN'),
 (111,2,'FILL',25,'OPEN'), (121,3,'CAKE-A',2,'OPEN'), (122,3,'CAKE-B',1,'OPEN'), (123,3,'CAKE-X',1,'OPEN');
INSERT INTO receipt(lot_id,receipt_no,quantity,source_ref,request_id) VALUES
 (101,'R-B',50.125,'PO-B','R-B'), (102,'R-M',50,'PO-M','R-M'), (103,'R-X',20,'PO-X','R-X');
INSERT INTO production(id,document_no,request_id,output_lot_id,output_quantity) VALUES
 (201,'P-F','P-F',111,50), (202,'P-A','P-A',121,12), (203,'P-B','P-B',122,8), (204,'P-X','P-X',123,1);
INSERT INTO prod_input(production_id,line_no,input_lot_id,quantity) VALUES
 (201,1,101,2.125), (201,2,101,7), (201,3,102,10), (202,1,111,25), (202,2,101,1),
 (203,1,101,1), (203,2,102,2), (204,1,103,10);
INSERT INTO shipment(id,document_no,request_id,store_id) VALUES (301,'SH-E','SH-E',1),(302,'SH-W','SH-W',2);
INSERT INTO ship_line(id,shipment_id,line_no,lot_id,quantity) VALUES
 (401,301,1,121,3), (402,301,2,121,3), (403,302,1,121,4), (404,302,2,122,7);
