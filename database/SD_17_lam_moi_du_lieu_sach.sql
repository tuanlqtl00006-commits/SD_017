-- =================================================================
-- LÀM MỚI DỮ LIỆU CHUẨN SẠCH & PHONG PHÚ ĐẾN NGÀY HIỆN TẠI
-- (CHẠY SAU SD_17_du_lieu_day_du.sql)
-- Chạy: sqlcmd -S localhost,1433 -d shop_cau_long_footstyle -U sa -P 223600 -C -I -f 65001 -i database\SD_17_lam_moi_du_lieu_sach.sql
-- =================================================================
SET NOCOUNT ON;
SET XACT_ABORT ON;
SET QUOTED_IDENTIFIER ON;
GO

USE shop_cau_long_footstyle;
GO

BEGIN TRAN;

DECLARE @now DATETIME = GETDATE();
DECLARE @today DATE = CAST(@now AS DATE);
DECLARE @yesterday DATE = DATEADD(DAY, -1, @today);
DECLARE @day0 DATETIME = CAST(@today AS DATETIME);
DECLARE @month_start DATETIME = DATEFROMPARTS(YEAR(@today), MONTH(@today), 1);
DECLARE @month_end DATETIME = DATEADD(SECOND, -1, DATEADD(MONTH, 1, @month_start));
DECLARE @next_month_start DATETIME = DATEADD(MONTH, 1, @month_start);
DECLARE @next_month_end DATETIME = DATEADD(SECOND, -1, DATEADD(MONTH, 2, @month_start));
DECLARE @schedule_end DATE = CASE WHEN DATEADD(DAY, 15, @today) > '2026-12-31' THEN DATEADD(DAY, 15, @today) ELSE '2026-12-31' END;
DECLARE @bcrypt_123456 VARCHAR(100) = '$2a$10$UR3It/fPX686MOqwRpleUu7WKaOFOHyfdyGTATi9fbem.uWNrYVVi';

-- =================================================================
-- 1. CHUẨN HÓA DỮ LIỆU GỐC (KHÁCH HÀNG, ĐƠN TRẠNG THÁI 8, TỒN KHO, CHAT)
-- =================================================================

UPDATE khach_hang
SET ho_ten = N'Lê Quốc Tuấn', ngay_cap_nhat = @now
WHERE ma_khach_hang = 'KH41';

-- Chuyển toàn bộ đơn trạng thái 8 (Giao hàng thất bại cũ) về trạng thái 0 (Đã hủy)
DELETE FROM lich_su_thanh_toan
WHERE id_hoa_don IN (SELECT id FROM hoa_don WHERE trang_thai = 8);

UPDATE lich_su_hoa_don
SET hanh_dong = N'Đã hủy',
    mo_ta = N'Đơn hàng đã hủy'
WHERE id_hoa_don IN (SELECT id FROM hoa_don WHERE trang_thai = 8)
  AND hanh_dong = N'Giao hàng thất bại';

UPDATE hoa_don
SET trang_thai = 0,
    ngay_cap_nhat = @now
WHERE trang_thai = 8;

-- Đảm bảo mọi biến thể đều có tồn kho dồi dào (>= 18)
UPDATE san_pham_chi_tiet
SET so_luong_ton = 18 + (id % 15),
    ngay_cap_nhat = @now
WHERE so_luong_ton < 18;

-- Đồng bộ tên và mô tả đợt giảm giá DGG13
UPDATE dot_giam_gia
SET ten_dot = N'Ưu đãi vợt cho người mới tháng 11',
    mo_ta = N'Vợt Yonex cho người mới giảm 26%'
WHERE ma_dot = 'DGG13';

-- Dọn sạch chat rác/mồ côi (chỉ giữ nhóm chat chung "Cả cửa hàng" id = 1)
DELETE FROM tin_nhan WHERE id_hoi_thoai <> 1;
DELETE FROM thanh_vien_hoi_thoai WHERE id_hoi_thoai <> 1;
DELETE FROM hoi_thoai WHERE id <> 1;

INSERT INTO thanh_vien_hoi_thoai (id_hoi_thoai, id_nhan_vien, id_tin_nhan_da_doc, ngay_tham_gia)
SELECT 1, nv.id, 0, '2026-11-02T08:00:00'
FROM nhan_vien nv
WHERE nv.trang_thai = 1
  AND NOT EXISTS (
      SELECT 1 FROM thanh_vien_hoi_thoai tv WHERE tv.id_hoi_thoai = 1 AND tv.id_nhan_vien = nv.id
  );

DECLARE @elapsed_min INT = DATEDIFF(MINUTE, @day0, @now);
DECLARE @t_chat_1 DATETIME = DATEADD(HOUR, 9, CAST(@yesterday AS DATETIME));
DECLARE @t_chat_2 DATETIME = DATEADD(HOUR, 15, CAST(@yesterday AS DATETIME));
DECLARE @t_chat_3 DATETIME = DATEADD(MINUTE, -(@elapsed_min * 40 / 100), @now);
DECLARE @t_chat_4 DATETIME = DATEADD(MINUTE, -(@elapsed_min * 10 / 100), @now);

INSERT INTO tin_nhan (id_hoi_thoai, loai_nguoi_gui, id_nhan_vien, ten_nguoi_gui, noi_dung, thoi_gian) VALUES
(1, 2, 1, N'Nguyễn Hoàng Long', N'Mọi người nhớ kiểm tra đơn đặt hàng trực tuyến đầu mỗi ca và áp dụng đúng chương trình giảm giá hiện hành nhé.', @t_chat_1),
(1, 2, 3, N'Lê Quốc Bảo', N'Em đã đối chiếu tồn kho nhóm vợt Yonex và Li-Ning, tất cả biến thể đều đủ hàng để bán cuối năm ạ.', @t_chat_2),
(1, 2, 4, N'Phạm Minh Anh', N'Dạ hôm nay có khá nhiều đơn online chờ xác nhận, ca sáng em xử lý và đóng gói dần nhé anh.', @t_chat_3),
(1, 2, 5, N'Vũ Hoàng Nam', N'Chiều nay em trực tiếp nhận đơn bàn giao cho GHN và Viettel Post đúng giờ ạ.', @t_chat_4);

UPDATE hoi_thoai SET ngay_cap_nhat = @t_chat_4 WHERE id = 1;

-- =================================================================
-- 2. BỔ SUNG 20 KHÁCH HÀNG MỚI (KH42–KH61) + ĐỊA CHỈ MẶC ĐỊNH
-- =================================================================
DECLARE @kh_new TABLE (
    ma_kh VARCHAR(20),
    ho_ten NVARCHAR(255),
    ngay_sinh DATE,
    gioi_tinh TINYINT,
    sdt VARCHAR(15),
    email VARCHAR(100),
    ngay_tao DATETIME,
    dc_chi_tiet NVARCHAR(300),
    phuong_xa NVARCHAR(100),
    quan_huyen NVARCHAR(100),
    tinh_thanh NVARCHAR(100)
);

INSERT INTO @kh_new (ma_kh, ho_ten, ngay_sinh, gioi_tinh, sdt, email, ngay_tao, dc_chi_tiet, phuong_xa, quan_huyen, tinh_thanh) VALUES
('KH42', N'Nguyễn Minh Khôi',     '1994-03-12', 1, '0912345042', 'khoi.nm42@footstyle.vn',   '2026-09-05T09:15:00', N'12 Nguyễn Trãi',           N'Phường Thượng Đình',  N'Quận Thanh Xuân',    N'Thành phố Hà Nội'),
('KH43', N'Trần Thảo Vy',         '1998-07-24', 0, '0912345043', 'vy.tt43@footstyle.vn',     '2026-09-10T10:30:00', N'88 Cách Mạng Tháng 8',     N'Phường 6',            N'Quận 3',             N'Thành phố Hồ Chí Minh'),
('KH44', N'Lê Gia Huy',           '1991-11-08', 1, '0912345044', 'huy.lg44@footstyle.vn',    '2026-09-14T14:20:00', N'45 Nguyễn Văn Linh',       N'Phường Nam Dương',    N'Quận Hải Châu',      N'Thành phố Đà Nẵng'),
('KH45', N'Phạm Ngọc Hân',        '1999-01-19', 0, '0912345045', 'han.pn45@footstyle.vn',    '2026-09-18T16:45:00', N'102 Lạch Tray',            N'Phường Lạch Tray',    N'Quận Ngô Quyền',     N'Thành phố Hải Phòng'),
('KH46', N'Hoàng Đức Thịnh',      '1989-05-27', 1, '0912345046', 'thinh.hd46@footstyle.vn',  '2026-09-23T08:50:00', N'76 Đường 30 Tháng 4',      N'Phường An Phú',       N'Quận Ninh Kiều',     N'Thành phố Cần Thơ'),
('KH47', N'Vũ Khánh Linh',        '2000-09-03', 0, '0912345047', 'linh.vk47@footstyle.vn',   '2026-09-29T11:10:00', N'215 Trần Hưng Đạo',        N'Phường Tiền An',      N'Thành phố Bắc Ninh', N'Tỉnh Bắc Ninh'),
('KH48', N'Đặng Quốc Dũng',       '1993-12-15', 1, '0912345048', 'dung.dq48@footstyle.vn',   '2026-10-04T15:00:00', N'54 Đại lộ Bình Dương',     N'Phường Phú Hòa',      N'Thành phố Thủ Dầu Một', N'Tỉnh Bình Dương'),
('KH49', N'Bùi Phương Nhi',       '1997-04-28', 0, '0912345049', 'nhi.bp49@footstyle.vn',    '2026-10-08T09:40:00', N'133 Phạm Văn Thuận',       N'Phường Tân Tiến',     N'Thành phố Biên Hòa', N'Tỉnh Đồng Nai'),
('KH50', N'Đỗ Thanh Tùng',        '1990-08-11', 1, '0912345050', 'tung.dt50@footstyle.vn',   '2026-10-12T13:25:00', N'67 Xuân Thủy',             N'Phường Dịch Vọng Hậu', N'Quận Cầu Giấy',      N'Thành phố Hà Nội'),
('KH51', N'Ngô Bảo Trâm',         '2001-02-14', 0, '0912345051', 'tram.nb51@footstyle.vn',   '2026-10-17T17:15:00', N'309 Phan Xích Long',       N'Phường 2',            N'Quận Phú Nhuận',     N'Thành phố Hồ Chí Minh'),
('KH52', N'Dương Hoàng Phúc',     '1995-06-30', 1, '0912345052', 'phuc.dh52@footstyle.vn',   '2026-10-22T10:05:00', N'92 Điện Biên Phủ',         N'Phường Thanh Khê Đông', N'Quận Thanh Khê',     N'Thành phố Đà Nẵng'),
('KH53', N'Lý Mai Phương',        '1996-10-09', 0, '0912345053', 'phuong.lm53@footstyle.vn', '2026-10-27T14:55:00', N'18 Tô Hiệu',               N'Phường Trại Cau',     N'Quận Lê Chân',       N'Thành phố Hải Phòng'),
('KH54', N'Phan Trung Kiên',      '1988-03-22', 1, '0912345054', 'kien.pt54@footstyle.vn',   '2026-11-02T09:00:00', N'144 Mậu Thân',             N'Phường An Hòa',       N'Quận Ninh Kiều',     N'Thành phố Cần Thơ'),
('KH55', N'Hồ Bích Ngọc',         '2002-07-07', 0, '0912345055', 'ngoc.hb55@footstyle.vn',   '2026-11-07T16:10:00', N'29 Lý Thái Tổ',            N'Phường Suối Hoa',     N'Thành phố Bắc Ninh', N'Tỉnh Bắc Ninh'),
('KH56', N'Trương Anh Khoa',      '1992-11-26', 1, '0912345056', 'khoa.ta56@footstyle.vn',   '2026-11-13T11:35:00', N'410 Yersin',               N'Phường Hiệp Thành',   N'Thành phố Thủ Dầu Một', N'Tỉnh Bình Dương'),
('KH57', N'Mai Quỳnh Anh',        '1998-04-05', 0, '0912345057', 'anh.mq57@footstyle.vn',    '2026-11-19T15:20:00', N'77 Nguyễn Ái Quốc',        N'Phường Tân Phong',    N'Thành phố Biên Hòa', N'Tỉnh Đồng Nai'),
('KH58', N'Đinh Công Minh',       '1994-09-16', 1, '0912345058', 'minh.dc58@footstyle.vn',   '2026-11-25T10:45:00', N'250 Kim Mã',               N'Phường Kim Mã',       N'Quận Ba Đình',       N'Thành phố Hà Nội'),
('KH59', N'Võ Yến Nhi',           '1997-12-01', 0, '0912345059', 'nhi.vy59@footstyle.vn',    '2026-12-02T09:25:00', N'158 Nguyễn Gia Trí',       N'Phường 25',           N'Quận Bình Thạnh',    N'Thành phố Hồ Chí Minh'),
('KH60', N'Cao Hải Đăng',         '1991-01-29', 1, '0912345060', 'dang.ch60@footstyle.vn',   '2026-12-06T14:00:00', N'31 Quang Trung',           N'Phường Thạch Thang',  N'Quận Hải Châu',      N'Thành phố Đà Nẵng'),
('KH61', N'Lương Thu Thủy',       '1999-06-18', 0, '0912345061', 'thuy.lt61@footstyle.vn',   '2026-12-11T16:30:00', N'59 Giải Phóng',            N'Phường Đồng Tâm',     N'Quận Hai Bà Trưng',  N'Thành phố Hà Nội');

INSERT INTO khach_hang (ma_khach_hang, ho_ten, ngay_sinh, gioi_tinh, sdt, email, mat_khau, anh_dai_dien, ngay_tao, ngay_cap_nhat, trang_thai)
SELECT n.ma_kh, n.ho_ten, n.ngay_sinh, n.gioi_tinh, n.sdt, n.email, @bcrypt_123456, NULL, n.ngay_tao, n.ngay_tao, 1
FROM @kh_new n
WHERE NOT EXISTS (SELECT 1 FROM khach_hang kh WHERE kh.ma_khach_hang = n.ma_kh OR kh.sdt = n.sdt OR kh.email = n.email);

INSERT INTO dia_chi_khach_hang (id_khach_hang, ho_ten_nguoi_nhan, sdt_nguoi_nhan, dia_chi_chi_tiet, phuong_xa, quan_huyen, tinh_thanh, la_mac_dinh, trang_thai, ngay_tao, ngay_cap_nhat)
SELECT kh.id, n.ho_ten, n.sdt, n.dc_chi_tiet, n.phuong_xa, n.quan_huyen, n.tinh_thanh, 1, 1, n.ngay_tao, n.ngay_tao
FROM @kh_new n
JOIN khach_hang kh ON kh.ma_khach_hang = n.ma_kh
WHERE NOT EXISTS (SELECT 1 FROM dia_chi_khach_hang dc WHERE dc.id_khach_hang = kh.id);

-- =================================================================
-- 3. LÀM MỚI & BỔ SUNG ĐỢT GIẢM GIÁ (DGG15, DGG16, DGG17, DGG18)
-- =================================================================
UPDATE dot_giam_gia
SET ngay_bat_dau = DATEADD(DAY, -10, CAST(@today AS DATETIME)),
    ngay_ket_thuc = DATEADD(SECOND, -1, DATEADD(DAY, 10, CAST(@today AS DATETIME))),
    trang_thai = 1
WHERE ma_dot IN ('DGG15', 'DGG16');

IF NOT EXISTS (SELECT 1 FROM dot_giam_gia WHERE ma_dot = 'DGG17')
BEGIN
    INSERT INTO dot_giam_gia (ma_dot, ten_dot, phan_tram_giam_dot, ngay_bat_dau, ngay_ket_thuc, mo_ta, ngay_tao, trang_thai)
    VALUES ('DGG17', N'Sale Cuối Năm - Giảm 15%', 15, @month_start, @month_end, N'Ưu đãi cuối năm giảm 15% cho các mẫu vợt bán chạy', DATEADD(DAY, -2, @month_start), 1);

    DECLARE @id_dgg17 INT = SCOPE_IDENTITY();
    INSERT INTO dot_giam_gia_chi_tiet (id_san_pham_chi_tiet, id_dot_giam_gia, phan_tram_giam_bien_the, trang_thai)
    SELECT TOP 12 spct.id, @id_dgg17, 15, 1
    FROM san_pham_chi_tiet spct
    WHERE spct.trang_thai = 1
      AND NOT EXISTS (
          SELECT 1
          FROM dot_giam_gia_chi_tiet ct
          JOIN dot_giam_gia d ON d.id = ct.id_dot_giam_gia
          WHERE ct.id_san_pham_chi_tiet = spct.id
            AND d.ma_dot IN ('DGG15', 'DGG16')
      )
    ORDER BY spct.id;
END;

IF NOT EXISTS (SELECT 1 FROM dot_giam_gia WHERE ma_dot = 'DGG18')
BEGIN
    INSERT INTO dot_giam_gia (ma_dot, ten_dot, phan_tram_giam_dot, ngay_bat_dau, ngay_ket_thuc, mo_ta, ngay_tao, trang_thai)
    VALUES ('DGG18', N'Chào Xuân 2027 - Giảm 20%', 20, @next_month_start, @next_month_end, N'Chương trình mở bán đầu năm mới 2027', @now, 1);

    DECLARE @id_dgg18 INT = SCOPE_IDENTITY();
    INSERT INTO dot_giam_gia_chi_tiet (id_san_pham_chi_tiet, id_dot_giam_gia, phan_tram_giam_bien_the, trang_thai)
    SELECT TOP 10 spct.id, @id_dgg18, 20, 1
    FROM san_pham_chi_tiet spct
    WHERE spct.trang_thai = 1
      AND NOT EXISTS (
          SELECT 1
          FROM dot_giam_gia_chi_tiet ct
          JOIN dot_giam_gia d ON d.id = ct.id_dot_giam_gia
          WHERE ct.id_san_pham_chi_tiet = spct.id
            AND d.ma_dot IN ('DGG15', 'DGG16', 'DGG17')
      )
    ORDER BY spct.id;
END;

-- =================================================================
-- 4. BỔ SUNG PHIẾU GIẢM GIÁ CÔNG KHAI, CÁ NHÂN & SẮP DIỄN RA
-- =================================================================
IF NOT EXISTS (SELECT 1 FROM phieu_giam_gia WHERE ma_phieu = 'VCHNOEL10')
BEGIN
    INSERT INTO phieu_giam_gia (
        ma_phieu, ten_phieu, doi_tuong_ap_dung, loai_giam, gia_tri_giam,
        giam_toi_da, gia_tri_don_hang_toi_thieu, so_luong, so_luong_da_dung,
        gioi_han_moi_khach, ngay_bat_dau, ngay_ket_thuc, ngay_tao, trang_thai
    ) VALUES (
        'VCHNOEL10', N'Ưu đãi tháng này - Giảm 10%', 1, 1, 10,
        250000, 1000000, 400, 0,
        3, @month_start, @month_end, DATEADD(DAY, -3, @month_start), 1
    );
END;

IF NOT EXISTS (SELECT 1 FROM phieu_giam_gia WHERE ma_phieu = 'VCHDEC50K')
BEGIN
    INSERT INTO phieu_giam_gia (
        ma_phieu, ten_phieu, doi_tuong_ap_dung, loai_giam, gia_tri_giam,
        giam_toi_da, gia_tri_don_hang_toi_thieu, so_luong, so_luong_da_dung,
        gioi_han_moi_khach, ngay_bat_dau, ngay_ket_thuc, ngay_tao, trang_thai
    ) VALUES (
        'VCHDEC50K', N'Giảm 50K cho đơn từ 600K', 1, 2, 50000,
        NULL, 600000, 400, 0,
        3, @month_start, @month_end, DATEADD(DAY, -3, @month_start), 1
    );
END;

IF NOT EXISTS (SELECT 1 FROM phieu_giam_gia WHERE ma_phieu = 'VCHXMAS200')
BEGIN
    INSERT INTO phieu_giam_gia (
        ma_phieu, ten_phieu, doi_tuong_ap_dung, loai_giam, gia_tri_giam,
        giam_toi_da, gia_tri_don_hang_toi_thieu, so_luong, so_luong_da_dung,
        gioi_han_moi_khach, ngay_bat_dau, ngay_ket_thuc, ngay_tao, trang_thai
    ) VALUES (
        'VCHXMAS200', N'Ưu đãi đơn lớn - Giảm 200K', 1, 2, 200000,
        NULL, 2500000, 300, 0,
        2, @month_start, @month_end, DATEADD(DAY, -2, @month_start), 1
    );
END;

IF NOT EXISTS (SELECT 1 FROM phieu_giam_gia WHERE ma_phieu = 'VCHFS150K')
BEGIN
    INSERT INTO phieu_giam_gia (
        ma_phieu, ten_phieu, doi_tuong_ap_dung, loai_giam, gia_tri_giam,
        giam_toi_da, gia_tri_don_hang_toi_thieu, so_luong, so_luong_da_dung,
        gioi_han_moi_khach, ngay_bat_dau, ngay_ket_thuc, ngay_tao, trang_thai
    ) VALUES (
        'VCHFS150K', N'Khuyến mãi tháng này - Giảm 12%', 1, 1, 12,
        350000, 2000000, 300, 0,
        2, @month_start, @month_end, DATEADD(DAY, -2, @month_start), 1
    );
END;

IF NOT EXISTS (SELECT 1 FROM phieu_giam_gia WHERE ma_phieu = 'VCHVIP300')
BEGIN
    INSERT INTO phieu_giam_gia (
        ma_phieu, ten_phieu, doi_tuong_ap_dung, loai_giam, gia_tri_giam,
        giam_toi_da, gia_tri_don_hang_toi_thieu, so_luong, so_luong_da_dung,
        gioi_han_moi_khach, ngay_bat_dau, ngay_ket_thuc, ngay_tao, trang_thai
    ) VALUES (
        'VCHVIP300', N'Tri ân khách VIP - Giảm 300K', 2, 2, 300000,
        NULL, 2000000, 30, 0,
        1, @month_start, @month_end, DATEADD(DAY, -1, @month_start), 1
    );
END;

IF NOT EXISTS (SELECT 1 FROM phieu_giam_gia WHERE ma_phieu = 'VCHFS30K')
BEGIN
    INSERT INTO phieu_giam_gia (
        ma_phieu, ten_phieu, doi_tuong_ap_dung, loai_giam, gia_tri_giam,
        giam_toi_da, gia_tri_don_hang_toi_thieu, so_luong, so_luong_da_dung,
        gioi_han_moi_khach, ngay_bat_dau, ngay_ket_thuc, ngay_tao, trang_thai
    ) VALUES (
        'VCHFS30K', N'Chào khách mới - Giảm 30K', 1, 2, 30000,
        NULL, 300000, 500, 0,
        3, @month_start, @month_end, DATEADD(DAY, -2, @month_start), 1
    );
END;

IF NOT EXISTS (SELECT 1 FROM phieu_giam_gia WHERE ma_phieu = 'VCHDEC80K')
BEGIN
    INSERT INTO phieu_giam_gia (
        ma_phieu, ten_phieu, doi_tuong_ap_dung, loai_giam, gia_tri_giam,
        giam_toi_da, gia_tri_don_hang_toi_thieu, so_luong, so_luong_da_dung,
        gioi_han_moi_khach, ngay_bat_dau, ngay_ket_thuc, ngay_tao, trang_thai
    ) VALUES (
        'VCHDEC80K', N'Giảm 80K cho đơn từ 900K', 1, 2, 80000,
        NULL, 900000, 350, 0,
        3, @month_start, @month_end, DATEADD(DAY, -2, @month_start), 1
    );
END;

IF NOT EXISTS (SELECT 1 FROM phieu_giam_gia WHERE ma_phieu = 'VCHNOEL100')
BEGIN
    INSERT INTO phieu_giam_gia (
        ma_phieu, ten_phieu, doi_tuong_ap_dung, loai_giam, gia_tri_giam,
        giam_toi_da, gia_tri_don_hang_toi_thieu, so_luong, so_luong_da_dung,
        gioi_han_moi_khach, ngay_bat_dau, ngay_ket_thuc, ngay_tao, trang_thai
    ) VALUES (
        'VCHNOEL100', N'Giáng Sinh an lành - Giảm 100K', 1, 2, 100000,
        NULL, 1200000, 350, 0,
        2, @month_start, @month_end, DATEADD(DAY, -2, @month_start), 1
    );
END;

IF NOT EXISTS (SELECT 1 FROM phieu_giam_gia WHERE ma_phieu = 'VCHEND150')
BEGIN
    INSERT INTO phieu_giam_gia (
        ma_phieu, ten_phieu, doi_tuong_ap_dung, loai_giam, gia_tri_giam,
        giam_toi_da, gia_tri_don_hang_toi_thieu, so_luong, so_luong_da_dung,
        gioi_han_moi_khach, ngay_bat_dau, ngay_ket_thuc, ngay_tao, trang_thai
    ) VALUES (
        'VCHEND150', N'Ưu đãi cuối tuần - Giảm 150K', 1, 2, 150000,
        NULL, 1800000, 250, 0,
        2, @month_start, @month_end, DATEADD(DAY, -1, @month_start), 1
    );
END;

IF NOT EXISTS (SELECT 1 FROM phieu_giam_gia WHERE ma_phieu = 'VCHPRO15')
BEGIN
    INSERT INTO phieu_giam_gia (
        ma_phieu, ten_phieu, doi_tuong_ap_dung, loai_giam, gia_tri_giam,
        giam_toi_da, gia_tri_don_hang_toi_thieu, so_luong, so_luong_da_dung,
        gioi_han_moi_khach, ngay_bat_dau, ngay_ket_thuc, ngay_tao, trang_thai
    ) VALUES (
        'VCHPRO15', N'Vợt cao cấp - Giảm 15%', 1, 1, 15,
        500000, 3500000, 200, 0,
        2, @month_start, @month_end, DATEADD(DAY, -1, @month_start), 1
    );
END;

IF NOT EXISTS (SELECT 1 FROM phieu_giam_gia WHERE ma_phieu = 'VCHMEGA500')
BEGIN
    INSERT INTO phieu_giam_gia (
        ma_phieu, ten_phieu, doi_tuong_ap_dung, loai_giam, gia_tri_giam,
        giam_toi_da, gia_tri_don_hang_toi_thieu, so_luong, so_luong_da_dung,
        gioi_han_moi_khach, ngay_bat_dau, ngay_ket_thuc, ngay_tao, trang_thai
    ) VALUES (
        'VCHMEGA500', N'Siêu đơn lớn - Giảm 500K', 1, 2, 500000,
        NULL, 5000000, 100, 0,
        1, @month_start, @month_end, DATEADD(DAY, -1, @month_start), 1
    );
END;

IF NOT EXISTS (SELECT 1 FROM phieu_giam_gia WHERE ma_phieu = 'VCHTHAN100')
BEGIN
    INSERT INTO phieu_giam_gia (
        ma_phieu, ten_phieu, doi_tuong_ap_dung, loai_giam, gia_tri_giam,
        giam_toi_da, gia_tri_don_hang_toi_thieu, so_luong, so_luong_da_dung,
        gioi_han_moi_khach, ngay_bat_dau, ngay_ket_thuc, ngay_tao, trang_thai
    ) VALUES (
        'VCHTHAN100', N'Quà khách hàng thân thiết - Giảm 100K', 2, 2, 100000,
        NULL, 1000000, 25, 0,
        1, @month_start, @month_end, DATEADD(DAY, -1, @month_start), 1
    );
END;

IF NOT EXISTS (SELECT 1 FROM phieu_giam_gia WHERE ma_phieu = 'VCHSN200K')
BEGIN
    INSERT INTO phieu_giam_gia (
        ma_phieu, ten_phieu, doi_tuong_ap_dung, loai_giam, gia_tri_giam,
        giam_toi_da, gia_tri_don_hang_toi_thieu, so_luong, so_luong_da_dung,
        gioi_han_moi_khach, ngay_bat_dau, ngay_ket_thuc, ngay_tao, trang_thai
    ) VALUES (
        'VCHSN200K', N'Mừng sinh nhật tháng 12 - Giảm 200K', 2, 2, 200000,
        NULL, 1500000, 20, 0,
        1, @month_start, @month_end, DATEADD(DAY, -1, @month_start), 1
    );
END;

IF NOT EXISTS (SELECT 1 FROM phieu_giam_gia WHERE ma_phieu = 'VCHVIP20P')
BEGIN
    INSERT INTO phieu_giam_gia (
        ma_phieu, ten_phieu, doi_tuong_ap_dung, loai_giam, gia_tri_giam,
        giam_toi_da, gia_tri_don_hang_toi_thieu, so_luong, so_luong_da_dung,
        gioi_han_moi_khach, ngay_bat_dau, ngay_ket_thuc, ngay_tao, trang_thai
    ) VALUES (
        'VCHVIP20P', N'Đặc quyền hội viên VIP - Giảm 20%', 2, 1, 20,
        600000, 3000000, 20, 0,
        1, @month_start, @month_end, DATEADD(DAY, -1, @month_start), 1
    );
END;

IF NOT EXISTS (SELECT 1 FROM phieu_giam_gia WHERE ma_phieu = 'VCHNEW2027')
BEGIN
    INSERT INTO phieu_giam_gia (
        ma_phieu, ten_phieu, doi_tuong_ap_dung, loai_giam, gia_tri_giam,
        giam_toi_da, gia_tri_don_hang_toi_thieu, so_luong, so_luong_da_dung,
        gioi_han_moi_khach, ngay_bat_dau, ngay_ket_thuc, ngay_tao, trang_thai
    ) VALUES (
        'VCHNEW2027', N'Ưu đãi tháng tới - Giảm 15%', 1, 1, 15,
        300000, 1500000, 200, 0,
        1, @next_month_start, @next_month_end, @now, 1
    );
END;

IF NOT EXISTS (SELECT 1 FROM phieu_giam_gia WHERE ma_phieu = 'VCHTET2027')
BEGIN
    INSERT INTO phieu_giam_gia (
        ma_phieu, ten_phieu, doi_tuong_ap_dung, loai_giam, gia_tri_giam,
        giam_toi_da, gia_tri_don_hang_toi_thieu, so_luong, so_luong_da_dung,
        gioi_han_moi_khach, ngay_bat_dau, ngay_ket_thuc, ngay_tao, trang_thai
    ) VALUES (
        'VCHTET2027', N'Chào đón Tết 2027 - Giảm 18%', 1, 1, 18,
        450000, 2000000, 250, 0,
        2, @next_month_start, @next_month_end, @now, 1
    );
END;

IF NOT EXISTS (SELECT 1 FROM phieu_giam_gia WHERE ma_phieu = 'VCHXUAN150')
BEGIN
    INSERT INTO phieu_giam_gia (
        ma_phieu, ten_phieu, doi_tuong_ap_dung, loai_giam, gia_tri_giam,
        giam_toi_da, gia_tri_don_hang_toi_thieu, so_luong, so_luong_da_dung,
        gioi_han_moi_khach, ngay_bat_dau, ngay_ket_thuc, ngay_tao, trang_thai
    ) VALUES (
        'VCHXUAN150', N'Lì xì đầu xuân - Giảm 150K', 1, 2, 150000,
        NULL, 1200000, 300, 0,
        2, @next_month_start, @next_month_end, @now, 1
    );
END;

IF NOT EXISTS (SELECT 1 FROM phieu_giam_gia WHERE ma_phieu = 'VCHVIPTET')
BEGIN
    INSERT INTO phieu_giam_gia (
        ma_phieu, ten_phieu, doi_tuong_ap_dung, loai_giam, gia_tri_giam,
        giam_toi_da, gia_tri_don_hang_toi_thieu, so_luong, so_luong_da_dung,
        gioi_han_moi_khach, ngay_bat_dau, ngay_ket_thuc, ngay_tao, trang_thai
    ) VALUES (
        'VCHVIPTET', N'Tri ân Tết khách VIP - Giảm 400K', 2, 2, 400000,
        NULL, 3000000, 25, 0,
        1, @next_month_start, @next_month_end, @now, 1
    );
END;

IF NOT EXISTS (SELECT 1 FROM phieu_giam_gia WHERE ma_phieu = 'VCHBLACK11')
BEGIN
    INSERT INTO phieu_giam_gia (
        ma_phieu, ten_phieu, doi_tuong_ap_dung, loai_giam, gia_tri_giam,
        giam_toi_da, gia_tri_don_hang_toi_thieu, so_luong, so_luong_da_dung,
        gioi_han_moi_khach, ngay_bat_dau, ngay_ket_thuc, ngay_tao, trang_thai
    ) VALUES (
        'VCHBLACK11', N'Black Friday tháng 11 - Giảm 20%', 1, 1, 20,
        400000, 1500000, 200, 48,
        2, '2026-11-20T00:00:00', '2026-11-30T23:59:59', '2026-11-18T09:00:00', 1
    );
END;

IF NOT EXISTS (SELECT 1 FROM phieu_giam_gia WHERE ma_phieu = 'VCHPAUSE12')
BEGIN
    INSERT INTO phieu_giam_gia (
        ma_phieu, ten_phieu, doi_tuong_ap_dung, loai_giam, gia_tri_giam,
        giam_toi_da, gia_tri_don_hang_toi_thieu, so_luong, so_luong_da_dung,
        gioi_han_moi_khach, ngay_bat_dau, ngay_ket_thuc, ngay_tao, trang_thai
    ) VALUES (
        'VCHPAUSE12', N'Flash Sale 12/12 - Giảm 25%', 1, 1, 25,
        500000, 2500000, 100, 19,
        1, @month_start, @month_end, DATEADD(DAY, -1, @month_start), 0
    );
END;

DECLARE @id_vch_noel INT = (SELECT id FROM phieu_giam_gia WHERE ma_phieu = 'VCHNOEL10');
DECLARE @id_vch_dec50 INT = (SELECT id FROM phieu_giam_gia WHERE ma_phieu = 'VCHDEC50K');
DECLARE @id_vch_xmas200 INT = (SELECT id FROM phieu_giam_gia WHERE ma_phieu = 'VCHXMAS200');
DECLARE @id_vch_fs150 INT = (SELECT id FROM phieu_giam_gia WHERE ma_phieu = 'VCHFS150K');
DECLARE @id_vch_fs30 INT = (SELECT id FROM phieu_giam_gia WHERE ma_phieu = 'VCHFS30K');
DECLARE @id_vch_dec80 INT = (SELECT id FROM phieu_giam_gia WHERE ma_phieu = 'VCHDEC80K');
DECLARE @id_vch_noel100 INT = (SELECT id FROM phieu_giam_gia WHERE ma_phieu = 'VCHNOEL100');
DECLARE @id_vch_end150 INT = (SELECT id FROM phieu_giam_gia WHERE ma_phieu = 'VCHEND150');
DECLARE @id_vch_pro15 INT = (SELECT id FROM phieu_giam_gia WHERE ma_phieu = 'VCHPRO15');
DECLARE @id_vch_mega500 INT = (SELECT id FROM phieu_giam_gia WHERE ma_phieu = 'VCHMEGA500');
DECLARE @id_vch_vip300 INT = (SELECT id FROM phieu_giam_gia WHERE ma_phieu = 'VCHVIP300');
DECLARE @id_vch_than100 INT = (SELECT id FROM phieu_giam_gia WHERE ma_phieu = 'VCHTHAN100');
DECLARE @id_vch_sn200 INT = (SELECT id FROM phieu_giam_gia WHERE ma_phieu = 'VCHSN200K');
DECLARE @id_vch_vip20p INT = (SELECT id FROM phieu_giam_gia WHERE ma_phieu = 'VCHVIP20P');
DECLARE @id_vch_viptet INT = (SELECT id FROM phieu_giam_gia WHERE ma_phieu = 'VCHVIPTET');

-- Gán phiếu cá nhân VCHVIP300 cho 10 khách hàng (KH01–KH09, KH41)
INSERT INTO phieu_giam_gia_khach_hang (id_khach_hang, id_phieu_giam_gia, ngay_su_dung, trang_thai)
SELECT kh.id, @id_vch_vip300, NULL, 1
FROM khach_hang kh
WHERE kh.ma_khach_hang IN ('KH01','KH02','KH03','KH04','KH05','KH06','KH07','KH08','KH09','KH41')
  AND NOT EXISTS (
      SELECT 1 FROM phieu_giam_gia_khach_hang pk
      WHERE pk.id_khach_hang = kh.id AND pk.id_phieu_giam_gia = @id_vch_vip300
  );

-- Gán phiếu cá nhân VCHTHAN100 cho 12 khách hàng (KH10–KH21)
INSERT INTO phieu_giam_gia_khach_hang (id_khach_hang, id_phieu_giam_gia, ngay_su_dung, trang_thai)
SELECT kh.id, @id_vch_than100, NULL, 1
FROM khach_hang kh
WHERE kh.ma_khach_hang IN ('KH10','KH11','KH12','KH13','KH14','KH15','KH16','KH17','KH18','KH19','KH20','KH21')
  AND NOT EXISTS (
      SELECT 1 FROM phieu_giam_gia_khach_hang pk
      WHERE pk.id_khach_hang = kh.id AND pk.id_phieu_giam_gia = @id_vch_than100
  );

-- Gán phiếu cá nhân VCHSN200K cho 10 khách hàng (KH22–KH31)
INSERT INTO phieu_giam_gia_khach_hang (id_khach_hang, id_phieu_giam_gia, ngay_su_dung, trang_thai)
SELECT kh.id, @id_vch_sn200, NULL, 1
FROM khach_hang kh
WHERE kh.ma_khach_hang IN ('KH22','KH23','KH24','KH25','KH26','KH27','KH28','KH29','KH30','KH31')
  AND NOT EXISTS (
      SELECT 1 FROM phieu_giam_gia_khach_hang pk
      WHERE pk.id_khach_hang = kh.id AND pk.id_phieu_giam_gia = @id_vch_sn200
  );

-- Gán phiếu cá nhân VCHVIP20P cho 10 khách hàng (KH01–KH05, KH41–KH45)
INSERT INTO phieu_giam_gia_khach_hang (id_khach_hang, id_phieu_giam_gia, ngay_su_dung, trang_thai)
SELECT kh.id, @id_vch_vip20p, NULL, 1
FROM khach_hang kh
WHERE kh.ma_khach_hang IN ('KH01','KH02','KH03','KH04','KH05','KH41','KH42','KH43','KH44','KH45')
  AND NOT EXISTS (
      SELECT 1 FROM phieu_giam_gia_khach_hang pk
      WHERE pk.id_khach_hang = kh.id AND pk.id_phieu_giam_gia = @id_vch_vip20p
  );

-- Gán phiếu cá nhân VCHVIPTET cho 10 khách hàng (KH01–KH10)
INSERT INTO phieu_giam_gia_khach_hang (id_khach_hang, id_phieu_giam_gia, ngay_su_dung, trang_thai)
SELECT kh.id, @id_vch_viptet, NULL, 1
FROM khach_hang kh
WHERE kh.ma_khach_hang IN ('KH01','KH02','KH03','KH04','KH05','KH06','KH07','KH08','KH09','KH10')
  AND NOT EXISTS (
      SELECT 1 FROM phieu_giam_gia_khach_hang pk
      WHERE pk.id_khach_hang = kh.id AND pk.id_phieu_giam_gia = @id_vch_viptet
  );

-- =================================================================
-- 5. LẤP KÍN LỊCH LÀM VIỆC TỪ 02/11/2026 ĐẾN @schedule_end (3 CA/NGÀY)
-- =================================================================
DECLARE @nv_ca TABLE (thu_tu INT, id INT);
INSERT INTO @nv_ca (thu_tu, id)
SELECT ROW_NUMBER() OVER (ORDER BY ma_nhan_vien) - 1, id
FROM nhan_vien
WHERE ma_nhan_vien IN ('NV03', 'NV04', 'NV05') AND trang_thai = 1;

DECLARE @ca_list TABLE (thu_tu INT, id INT);
INSERT INTO @ca_list (thu_tu, id)
SELECT ROW_NUMBER() OVER (ORDER BY gio_bat_dau) - 1, id
FROM ca_lam_viec
WHERE trang_thai = 1;

DECLARE @d DATE = '2026-11-02', @day_idx INT = 0;
WHILE @d <= @schedule_end
BEGIN
    INSERT INTO lich_lam_viec (id_nhan_vien, id_ca_lam_viec, ngay_lam, trang_thai)
    SELECT nv.id, ca.id, @d, 1
    FROM @ca_list ca
    JOIN @nv_ca nv ON nv.thu_tu = (@day_idx + ca.thu_tu) % 3
    WHERE NOT EXISTS (
        SELECT 1 FROM lich_lam_viec l WHERE l.ngay_lam = @d AND l.id_ca_lam_viec = ca.id
    )
    AND NOT EXISTS (
        SELECT 1 FROM lich_lam_viec l WHERE l.ngay_lam = @d AND l.id_nhan_vien = nv.id AND l.id_ca_lam_viec = ca.id
    );

    SET @d = DATEADD(DAY, 1, @d);
    SET @day_idx += 1;
END;

-- =================================================================
-- 6. SINH GIAO CA & HÓA ĐƠN PHONG PHÚ TỪ 02/11/2026 ĐẾN @yesterday
-- =================================================================
DECLARE @spct_pool TABLE (rn INT IDENTITY(1,1), id INT, gia_ban DECIMAL(18,0));
INSERT INTO @spct_pool (id, gia_ban)
SELECT id, gia_ban
FROM san_pham_chi_tiet
WHERE trang_thai = 1 AND so_luong_ton > 0
ORDER BY id;
DECLARE @spct_count INT = (SELECT COUNT(*) FROM @spct_pool);

DECLARE @kh_pool TABLE (
    rn INT IDENTITY(1,1),
    id_kh INT,
    ho_ten NVARCHAR(255),
    sdt VARCHAR(15),
    dia_chi NVARCHAR(500)
);
INSERT INTO @kh_pool (id_kh, ho_ten, sdt, dia_chi)
SELECT kh.id, dc.ho_ten_nguoi_nhan, dc.sdt_nguoi_nhan,
       CONCAT(dc.dia_chi_chi_tiet,
              CASE WHEN NULLIF(dc.phuong_xa, '') IS NOT NULL THEN N', ' + dc.phuong_xa ELSE N'' END,
              CASE WHEN NULLIF(dc.quan_huyen, '') IS NOT NULL THEN N', ' + dc.quan_huyen ELSE N'' END,
              CASE WHEN NULLIF(dc.tinh_thanh, '') IS NOT NULL THEN N', ' + dc.tinh_thanh ELSE N'' END)
FROM khach_hang kh
CROSS APPLY (
    SELECT TOP 1 ho_ten_nguoi_nhan, sdt_nguoi_nhan, dia_chi_chi_tiet, phuong_xa, quan_huyen, tinh_thanh
    FROM dia_chi_khach_hang
    WHERE id_khach_hang = kh.id AND trang_thai = 1
    ORDER BY la_mac_dinh DESC, id ASC
) dc
WHERE kh.trang_thai = 1
ORDER BY kh.id;
DECLARE @kh_count INT = (SELECT COUNT(*) FROM @kh_pool);

DECLARE @next_hd_num INT = (SELECT ISNULL(MAX(CAST(SUBSTRING(ma_hoa_don, 3, 20) AS INT)), 956) + 1 FROM hoa_don WHERE ma_hoa_don LIKE 'HD[0-9]%');
DECLARE @next_gc_num INT = (SELECT ISNULL(MAX(CAST(SUBSTRING(ma_giao_ca, 3, 20) AS INT)), 143) + 1 FROM giao_ca WHERE ma_giao_ca LIKE 'GC[0-9]%');

DECLARE @cur_date DATE = '2026-11-02';
DECLARE @step INT = 0;

WHILE @cur_date <= @yesterday
BEGIN
    DECLARE @so_ca_ngay INT = CASE WHEN @cur_date = @yesterday THEN 3 ELSE 2 END;
    DECLARE @ca_thu INT = 1;
    DECLARE @last_id_nv INT = 3, @last_ten_nv NVARCHAR(255) = N'Lê Quốc Bảo';

    WHILE @ca_thu <= @so_ca_ngay
    BEGIN
        DECLARE @id_lich INT, @id_nv INT, @ten_nv NVARCHAR(255), @gio_bd TIME, @gio_kt TIME;
        SELECT TOP 1
            @id_lich = l.id,
            @id_nv = l.id_nhan_vien,
            @ten_nv = nv.ho_ten,
            @gio_bd = c.gio_bat_dau,
            @gio_kt = c.gio_ket_thuc
        FROM lich_lam_viec l
        JOIN ca_lam_viec c ON l.id_ca_lam_viec = c.id
        JOIN nhan_vien nv ON l.id_nhan_vien = nv.id
        WHERE l.ngay_lam = @cur_date AND c.ma_ca = CONCAT('CA0', @ca_thu)
        ORDER BY l.id;

        SET @last_id_nv = @id_nv;
        SET @last_ten_nv = @ten_nv;

        DECLARE @t_nhan DATETIME = DATEADD(MINUTE, -2, CAST(@cur_date AS DATETIME) + CAST(@gio_bd AS DATETIME));
        DECLARE @t_ket  DATETIME = DATEADD(MINUTE, 5, CAST(@cur_date AS DATETIME) + CAST(@gio_kt AS DATETIME));
        DECLARE @ma_gc VARCHAR(20) = CONCAT('GC', @next_gc_num);
        SET @next_gc_num += 1;

        DECLARE @id_gc INT;
        INSERT INTO giao_ca (
            ma_giao_ca, id_nhan_vien, id_lich_lam_viec, thoi_gian_nhan_ca, tien_dau_ca,
            thoi_gian_ket_ca, so_hoa_don, doanh_thu, tien_mat_thu, chuyen_khoan_thu,
            tien_mat_he_thong, tien_mat_thuc_te, chenh_lech, tien_ban_giao, trang_thai
        ) VALUES (
            @ma_gc, @id_nv, @id_lich, @t_nhan, 1000000,
            @t_ket, 0, 0, 0, 0,
            1000000, 1000000, 0, 1000000, 2
        );
        SET @id_gc = SCOPE_IDENTITY();

        -- 2 đến 3 đơn TẠI QUẦY mỗi ca
        DECLARE @pos_orders INT = CASE WHEN ((@step + @ca_thu) % 2 = 0) THEN 3 ELSE 2 END;
        DECLARE @p INT = 1;
        DECLARE @gc_so_hd INT = 0, @gc_tm DECIMAL(18,0) = 0, @gc_ck DECIMAL(18,0) = 0;

        WHILE @p <= @pos_orders
        BEGIN
            DECLARE @seed_p INT = @step * 17 + @ca_thu * 11 + @p * 13;
            DECLARE @spct_rn1 INT = (@seed_p % @spct_count) + 1;
            DECLARE @id_spct1 INT, @gia1 DECIMAL(18,0);
            SELECT @id_spct1 = id, @gia1 = gia_ban FROM @spct_pool WHERE rn = @spct_rn1;
            DECLARE @sl1 INT = CASE WHEN @gia1 < 1500000 AND (@seed_p % 2 = 0) THEN 2 ELSE 1 END;
            DECLARE @tong DECIMAL(18,0) = @gia1 * @sl1;

            -- ~35% hóa đơn có 2 sản phẩm khác nhau
            DECLARE @has_item2 BIT = CASE WHEN (@seed_p % 3 = 0) THEN 1 ELSE 0 END;
            DECLARE @id_spct2 INT = NULL, @gia2 DECIMAL(18,0) = 0, @sl2 INT = 0;
            IF @has_item2 = 1
            BEGIN
                DECLARE @spct_rn2 INT = ((@spct_rn1 + 16) % @spct_count) + 1;
                IF @spct_rn2 = @spct_rn1 SET @spct_rn2 = (@spct_rn1 % @spct_count) + 1;
                SELECT @id_spct2 = id, @gia2 = gia_ban FROM @spct_pool WHERE rn = @spct_rn2;
                SET @sl2 = 1;
                SET @tong = @tong + (@gia2 * @sl2);
            END

            DECLARE @id_pgg INT = NULL, @giam DECIMAL(18,0) = 0;
            IF @cur_date >= CAST(@month_start AS DATE)
            BEGIN
                IF (@seed_p % 11 = 0) AND @tong >= 5000000
                BEGIN
                    SET @id_pgg = @id_vch_mega500;
                    SET @giam = 500000;
                END
                ELSE IF (@seed_p % 10 = 0) AND @tong >= 3500000
                BEGIN
                    SET @id_pgg = @id_vch_pro15;
                    SET @giam = CASE WHEN FLOOR(@tong * 0.15) > 500000 THEN 500000 ELSE FLOOR(@tong * 0.15) END;
                END
                ELSE IF (@seed_p % 9 = 0) AND @tong >= 2500000
                BEGIN
                    SET @id_pgg = @id_vch_xmas200;
                    SET @giam = 200000;
                END
                ELSE IF (@seed_p % 8 = 0) AND @tong >= 2000000
                BEGIN
                    SET @id_pgg = @id_vch_fs150;
                    SET @giam = CASE WHEN FLOOR(@tong * 0.12) > 350000 THEN 350000 ELSE FLOOR(@tong * 0.12) END;
                END
                ELSE IF (@seed_p % 7 = 0) AND @tong >= 1800000
                BEGIN
                    SET @id_pgg = @id_vch_end150;
                    SET @giam = 150000;
                END
                ELSE IF (@seed_p % 6 = 0) AND @tong >= 1200000
                BEGIN
                    SET @id_pgg = @id_vch_noel100;
                    SET @giam = 100000;
                END
                ELSE IF (@seed_p % 5 = 0) AND @tong >= 1000000
                BEGIN
                    SET @id_pgg = @id_vch_noel;
                    SET @giam = CASE WHEN FLOOR(@tong * 0.10) > 250000 THEN 250000 ELSE FLOOR(@tong * 0.10) END;
                END
                ELSE IF (@seed_p % 4 = 0) AND @tong >= 900000
                BEGIN
                    SET @id_pgg = @id_vch_dec80;
                    SET @giam = 80000;
                END
                ELSE IF (@seed_p % 3 = 1) AND @tong >= 600000
                BEGIN
                    SET @id_pgg = @id_vch_dec50;
                    SET @giam = 50000;
                END
                ELSE IF (@seed_p % 3 = 2) AND @tong >= 300000
                BEGIN
                    SET @id_pgg = @id_vch_fs30;
                    SET @giam = 30000;
                END
            END

            DECLARE @thanh_tien DECIMAL(18,0) = @tong - @giam;
            DECLARE @pttt INT = CASE WHEN (@step + @ca_thu + @p) % 2 = 0 THEN 2 ELSE 1 END;
            DECLARE @kh_id_pos INT = CASE WHEN (@seed_p % 4 = 0) THEN NULL ELSE (SELECT id_kh FROM @kh_pool WHERE rn = ((@seed_p * 3) % @kh_count) + 1) END;
            DECLARE @t_hd DATETIME = DATEADD(MINUTE, 50 * @p + (@seed_p % 35), @t_nhan);
            DECLARE @ma_hd VARCHAR(50) = CONCAT('HD', @next_hd_num);
            SET @next_hd_num += 1;

            DECLARE @id_hd INT;
            INSERT INTO hoa_don (
                id_nhan_vien, id_khach_hang, id_phieu_giam_gia, id_phuong_thuc_thanh_toan,
                ma_hoa_don, loai_hoa_don, tong_tien, so_tien_giam, phi_van_chuyen, thanh_tien,
                ngay_tao, ngay_cap_nhat, trang_thai, id_giao_ca
            ) VALUES (
                @id_nv, @kh_id_pos, @id_pgg, @pttt,
                @ma_hd, 1, @tong, @giam, 0, @thanh_tien,
                @t_hd, DATEADD(MINUTE, 8, @t_hd), 6, @id_gc
            );
            SET @id_hd = SCOPE_IDENTITY();

            INSERT INTO hoa_don_chi_tiet (id_hoa_don, id_san_pham_chi_tiet, so_luong, don_gia, thanh_tien, trang_thai)
            VALUES (@id_hd, @id_spct1, @sl1, @gia1, @gia1 * @sl1, 1);
            IF @has_item2 = 1
            BEGIN
                INSERT INTO hoa_don_chi_tiet (id_hoa_don, id_san_pham_chi_tiet, so_luong, don_gia, thanh_tien, trang_thai)
                VALUES (@id_hd, @id_spct2, @sl2, @gia2, @gia2 * @sl2, 1);
            END

            INSERT INTO lich_su_hoa_don (id_hoa_don, nguoi_thao_tac, hanh_dong, thoi_gian, mo_ta) VALUES
            (@id_hd, @ten_nv, N'Tạo đơn hàng', @t_hd, N'Tạo hóa đơn tại quầy'),
            (@id_hd, @ten_nv, N'Đã hoàn thành', DATEADD(MINUTE, 8, @t_hd), N'Khách đã thanh toán, nhận hàng tại cửa hàng');

            INSERT INTO lich_su_thanh_toan (id_hoa_don, so_tien, ma_giao_dich, thoi_gian, trang_thai, mo_ta, nguoi_nhan, id_phuong_thuc_thanh_toan)
            VALUES (
                @id_hd, @thanh_tien,
                CASE WHEN @pttt = 2 THEN CONCAT('FT26', RIGHT('00000000' + CAST(@id_hd * 7919 AS VARCHAR(20)), 8)) ELSE NULL END,
                DATEADD(MINUTE, 8, @t_hd), 1,
                CASE WHEN @pttt = 2 THEN N'Chuyển khoản tại quầy' ELSE N'Thanh toán tiền mặt tại quầy' END,
                @ten_nv, @pttt
            );

            SET @gc_so_hd += 1;
            IF @pttt = 1 SET @gc_tm += @thanh_tien ELSE SET @gc_ck += @thanh_tien;
            SET @p += 1;
        END;

        UPDATE giao_ca
        SET so_hoa_don = @gc_so_hd,
            tien_mat_thu = @gc_tm,
            chuyen_khoan_thu = @gc_ck,
            doanh_thu = @gc_tm + @gc_ck,
            tien_mat_he_thong = 1000000 + @gc_tm,
            tien_mat_thuc_te = 1000000 + @gc_tm,
            chenh_lech = 0,
            tien_ban_giao = 1000000
        WHERE id = @id_gc;

        SET @ca_thu += 1;
    END;

    -- 2 đến 3 đơn TRỰC TUYẾN mỗi ngày
    DECLARE @onl_orders INT = CASE WHEN (@step % 2 = 0) THEN 3 ELSE 2 END;
    DECLARE @o INT = 1;

    WHILE @o <= @onl_orders
    BEGIN
        DECLARE @seed_o INT = @step * 23 + @o * 19;
        DECLARE @kh_rn INT = ((@seed_o * 5 + 11) % @kh_count) + 1;
        DECLARE @o_kh INT, @o_ten NVARCHAR(255), @o_sdt VARCHAR(15), @o_dc NVARCHAR(500);
        SELECT @o_kh = id_kh, @o_ten = ho_ten, @o_sdt = sdt, @o_dc = dia_chi FROM @kh_pool WHERE rn = @kh_rn;

        DECLARE @o_spct_rn1 INT = ((@seed_o * 3 + 7) % @spct_count) + 1;
        DECLARE @o_spct1 INT, @o_gia1 DECIMAL(18,0);
        SELECT @o_spct1 = id, @o_gia1 = gia_ban FROM @spct_pool WHERE rn = @o_spct_rn1;
        DECLARE @o_sl1 INT = CASE WHEN @o_gia1 < 1200000 THEN 2 ELSE 1 END;
        DECLARE @o_tong DECIMAL(18,0) = @o_gia1 * @o_sl1;

        DECLARE @o_has_item2 BIT = CASE WHEN (@seed_o % 3 = 1) THEN 1 ELSE 0 END;
        DECLARE @o_spct2 INT = NULL, @o_gia2 DECIMAL(18,0) = 0, @o_sl2 INT = 0;
        IF @o_has_item2 = 1
        BEGIN
            DECLARE @o_spct_rn2 INT = ((@o_spct_rn1 + 22) % @spct_count) + 1;
            IF @o_spct_rn2 = @o_spct_rn1 SET @o_spct_rn2 = (@o_spct_rn1 % @spct_count) + 1;
            SELECT @o_spct2 = id, @o_gia2 = gia_ban FROM @spct_pool WHERE rn = @o_spct_rn2;
            SET @o_sl2 = 1;
            SET @o_tong = @o_tong + (@o_gia2 * @o_sl2);
        END

        DECLARE @o_pgg INT = NULL, @o_giam DECIMAL(18,0) = 0;
        IF @cur_date >= CAST(@month_start AS DATE)
        BEGIN
            IF (@seed_o % 11 = 0) AND @o_tong >= 5000000
            BEGIN
                SET @o_pgg = @id_vch_mega500;
                SET @o_giam = 500000;
            END
            ELSE IF (@seed_o % 10 = 0) AND @o_tong >= 3500000
            BEGIN
                SET @o_pgg = @id_vch_pro15;
                SET @o_giam = CASE WHEN FLOOR(@o_tong * 0.15) > 500000 THEN 500000 ELSE FLOOR(@o_tong * 0.15) END;
            END
            ELSE IF (@seed_o % 9 = 0) AND @o_tong >= 2500000
            BEGIN
                SET @o_pgg = @id_vch_xmas200;
                SET @o_giam = 200000;
            END
            ELSE IF (@seed_o % 8 = 0) AND @o_tong >= 2000000
            BEGIN
                SET @o_pgg = @id_vch_fs150;
                SET @o_giam = CASE WHEN FLOOR(@o_tong * 0.12) > 350000 THEN 350000 ELSE FLOOR(@o_tong * 0.12) END;
            END
            ELSE IF (@seed_o % 7 = 0) AND @o_tong >= 1800000
            BEGIN
                SET @o_pgg = @id_vch_end150;
                SET @o_giam = 150000;
            END
            ELSE IF (@seed_o % 6 = 0) AND @o_tong >= 1200000
            BEGIN
                SET @o_pgg = @id_vch_noel100;
                SET @o_giam = 100000;
            END
            ELSE IF (@seed_o % 5 = 0) AND @o_tong >= 1000000
            BEGIN
                SET @o_pgg = @id_vch_noel;
                SET @o_giam = CASE WHEN FLOOR(@o_tong * 0.10) > 250000 THEN 250000 ELSE FLOOR(@o_tong * 0.10) END;
            END
            ELSE IF (@seed_o % 4 = 0) AND @o_tong >= 900000
            BEGIN
                SET @o_pgg = @id_vch_dec80;
                SET @o_giam = 80000;
            END
            ELSE IF (@seed_o % 3 = 1) AND @o_tong >= 600000
            BEGIN
                SET @o_pgg = @id_vch_dec50;
                SET @o_giam = 50000;
            END
            ELSE IF (@seed_o % 3 = 2) AND @o_tong >= 300000
            BEGIN
                SET @o_pgg = @id_vch_fs30;
                SET @o_giam = 30000;
            END
        END

        DECLARE @o_ship DECIMAL(18,0) = CASE WHEN @o_tong >= 2000000 THEN 0 ELSE 25000 END;
        DECLARE @o_tt DECIMAL(18,0) = @o_tong - @o_giam + @o_ship;
        DECLARE @o_pttt INT = CASE WHEN (@step + @o) % 2 = 0 THEN 2 ELSE 3 END;
        DECLARE @o_dvvc NVARCHAR(255) = CASE (@step + @o) % 3 WHEN 0 THEN N'Giao Hàng Nhanh' WHEN 1 THEN N'Viettel Post' ELSE N'Giao Hàng Tiết Kiệm' END;

        -- KHÔNG BAO GIỜ dùng trạng thái 8
        DECLARE @o_status TINYINT = 6;
        IF @cur_date = @yesterday
            SET @o_status = CASE @o WHEN 1 THEN 2 WHEN 2 THEN 3 WHEN 3 THEN 4 ELSE 5 END;
        ELSE IF @cur_date = DATEADD(DAY, -2, @today)
            SET @o_status = CASE @o WHEN 1 THEN 4 WHEN 2 THEN 5 ELSE 6 END;
        ELSE IF @cur_date = DATEADD(DAY, -3, @today)
            SET @o_status = CASE @o WHEN 1 THEN 5 ELSE 6 END;
        ELSE IF @seed_o % 16 = 7
            SET @o_status = 0;

        DECLARE @o_t_tao DATETIME = DATEADD(MINUTE, 10 + (@seed_o % 45), DATEADD(HOUR, 8 + (@o * 3) + (@step % 4), CAST(@cur_date AS DATETIME)));
        DECLARE @o_ma VARCHAR(50) = CONCAT('HD', @next_hd_num);
        SET @next_hd_num += 1;

        DECLARE @o_id_hd INT;
        INSERT INTO hoa_don (
            id_nhan_vien, id_khach_hang, id_phieu_giam_gia, id_phuong_thuc_thanh_toan,
            ma_hoa_don, loai_hoa_don, tong_tien, so_tien_giam, phi_van_chuyen, thanh_tien,
            don_vi_van_chuyen, ho_ten_nguoi_nhan, sdt_nguoi_nhan, dia_chi_giao_hang,
            ngay_giao_du_kien, ngay_giao_thuc_te, ngay_tao, ngay_cap_nhat, trang_thai, id_giao_ca
        ) VALUES (
            @last_id_nv, @o_kh, @o_pgg, @o_pttt,
            @o_ma, 2, @o_tong, @o_giam, @o_ship, @o_tt,
            @o_dvvc, @o_ten, @o_sdt, @o_dc,
            DATEADD(DAY, 3, @o_t_tao),
            CASE WHEN @o_status IN (5, 6) THEN DATEADD(DAY, 2, @o_t_tao) ELSE NULL END,
            @o_t_tao,
            CASE WHEN @o_status = 6 THEN DATEADD(DAY, 2, @o_t_tao) ELSE DATEADD(HOUR, 2, @o_t_tao) END,
            @o_status, NULL
        );
        SET @o_id_hd = SCOPE_IDENTITY();

        INSERT INTO hoa_don_chi_tiet (id_hoa_don, id_san_pham_chi_tiet, so_luong, don_gia, thanh_tien, trang_thai)
        VALUES (@o_id_hd, @o_spct1, @o_sl1, @o_gia1, @o_gia1 * @o_sl1, 1);
        IF @o_has_item2 = 1
        BEGIN
            INSERT INTO hoa_don_chi_tiet (id_hoa_don, id_san_pham_chi_tiet, so_luong, don_gia, thanh_tien, trang_thai)
            VALUES (@o_id_hd, @o_spct2, @o_sl2, @o_gia2, @o_gia2 * @o_sl2, 1);
        END

        INSERT INTO lich_su_hoa_don (id_hoa_don, nguoi_thao_tac, hanh_dong, thoi_gian, mo_ta)
        VALUES (@o_id_hd, N'Khách hàng', N'Tạo đơn hàng', @o_t_tao, N'Khách đặt hàng online');

        IF @o_status = 0
        BEGIN
            INSERT INTO lich_su_hoa_don (id_hoa_don, nguoi_thao_tac, hanh_dong, thoi_gian, mo_ta)
            VALUES (@o_id_hd, @last_ten_nv, N'Đã hủy', DATEADD(HOUR, 1, @o_t_tao), N'Khách hàng yêu cầu hủy đơn trước khi giao');
        END
        ELSE IF @o_status >= 2
        BEGIN
            INSERT INTO lich_su_hoa_don (id_hoa_don, nguoi_thao_tac, hanh_dong, thoi_gian, mo_ta)
            VALUES (@o_id_hd, @last_ten_nv, N'Đã xác nhận', DATEADD(MINUTE, 25, @o_t_tao), N'Nhân viên xác nhận đơn hàng');

            IF @o_status >= 3
            BEGIN
                INSERT INTO lich_su_hoa_don (id_hoa_don, nguoi_thao_tac, hanh_dong, thoi_gian, mo_ta)
                VALUES (@o_id_hd, @last_ten_nv, N'Chờ giao hàng', DATEADD(HOUR, 1, @o_t_tao), N'Đã đóng gói và bàn giao cho đơn vị vận chuyển');
            END
            IF @o_status >= 4
            BEGIN
                INSERT INTO lich_su_hoa_don (id_hoa_don, nguoi_thao_tac, hanh_dong, thoi_gian, mo_ta)
                VALUES (@o_id_hd, @last_ten_nv, N'Đang giao hàng', DATEADD(HOUR, 3, @o_t_tao), N'Đơn vị vận chuyển đang giao hàng tới khách');
            END
            IF @o_status >= 5
            BEGIN
                INSERT INTO lich_su_hoa_don (id_hoa_don, nguoi_thao_tac, hanh_dong, thoi_gian, mo_ta)
                VALUES (@o_id_hd, @last_ten_nv, N'Đã giao hàng', DATEADD(DAY, 1, @o_t_tao), N'Giao hàng thành công tới khách hàng');
            END
            IF @o_status = 6
            BEGIN
                INSERT INTO lich_su_hoa_don (id_hoa_don, nguoi_thao_tac, hanh_dong, thoi_gian, mo_ta)
                VALUES (@o_id_hd, @last_ten_nv, N'Đã hoàn thành', DATEADD(HOUR, 2, DATEADD(DAY, 1, @o_t_tao)), N'Đơn hàng hoàn thành');
            END
        END

        IF @o_status = 6 OR (@o_pttt = 2 AND @o_status <> 0)
        BEGIN
            INSERT INTO lich_su_thanh_toan (id_hoa_don, so_tien, ma_giao_dich, thoi_gian, trang_thai, mo_ta, nguoi_nhan, id_phuong_thuc_thanh_toan)
            VALUES (
                @o_id_hd, @o_tt,
                CASE WHEN @o_pttt = 2 THEN CONCAT('VNP26', RIGHT('00000000' + CAST(@o_id_hd * 6551 AS VARCHAR(20)), 8)) ELSE NULL END,
                CASE WHEN @o_pttt = 2 THEN DATEADD(MINUTE, 5, @o_t_tao) ELSE DATEADD(DAY, 1, @o_t_tao) END,
                1,
                CASE WHEN @o_pttt = 2 THEN N'Thanh toán chuyển khoản online' ELSE N'Thu hộ COD khi giao hàng' END,
                @last_ten_nv, @o_pttt
            );
        END

        SET @o += 1;
    END;

    SET @cur_date = DATEADD(DAY, 1, @cur_date);
    SET @step += 1;
END;

-- =================================================================
-- 7. TẠO 16 HÓA ĐƠN DEMO PHONG PHÚ CHO NGÀY HÔM NAY (@today)
--    (Sắp xếp tăng dần theo giờ mở cửa 08:00 -> @now, khớp thứ tự mã HD)
-- =================================================================
DECLARE @open_time DATETIME = CASE WHEN DATEADD(HOUR, 8, @day0) < @now THEN DATEADD(HOUR, 8, @day0) ELSE @day0 END;
DECLARE @span_min INT = CASE WHEN DATEDIFF(MINUTE, @open_time, @now) >= 16 THEN DATEDIFF(MINUTE, @open_time, @now) ELSE 0 END;

DECLARE @td_cfg TABLE (
    idx INT,
    loai TINYINT,
    tt TINYINT,
    pttt INT,
    id_nv INT,
    ten_nv NVARCHAR(100),
    kh_rn INT,
    sp_rn1 INT,
    sl1 INT,
    sp_rn2 INT,
    sl2 INT,
    vch_code VARCHAR(30),
    dvvc NVARCHAR(100)
);

INSERT INTO @td_cfg VALUES
-- 1 online hoàn thành sáng sớm
( 1, 2, 6, 2, 4, N'Phạm Minh Anh',     60,  7, 1, 16, 1, 'VCHPRO15',   N'Giao Hàng Nhanh'),
-- 4 đơn TẠI QUẦY hoàn thành (id_nhan_vien = 1, id_giao_ca = NULL)
( 2, 1, 6, 1, 1, N'Nguyễn Hoàng Long',  1,  1, 1, 12, 1, 'VCHMEGA500', NULL),
( 3, 1, 6, 2, 1, N'Nguyễn Hoàng Long',  0,  3, 1,  0, 0, 'VCHDEC80K',  NULL),
( 4, 1, 6, 1, 1, N'Nguyễn Hoàng Long', 42,  5, 1, 18, 1, 'VCHXMAS200', NULL),
( 5, 1, 6, 2, 1, N'Nguyễn Hoàng Long',  4,  8, 1,  0, 0, 'VCHNOEL100', NULL),
-- 1 online Đã giao hàng
( 6, 2, 5, 3, 5, N'Vũ Hoàng Nam',      58, 33, 1,  0, 0, 'VCHEND150',  N'Viettel Post'),
-- 2 online Đang giao hàng
( 7, 2, 4, 3, 4, N'Phạm Minh Anh',      5, 42, 1,  0, 0, NULL,         N'Giao Hàng Nhanh'),
( 8, 2, 4, 2, 5, N'Vũ Hoàng Nam',      55, 11, 1, 26, 1, 'VCHFS150K',  N'Giao Hàng Tiết Kiệm'),
-- 2 online Chờ giao hàng
( 9, 2, 3, 3, 3, N'Lê Quốc Bảo',        6, 19, 1,  0, 0, 'VCHDEC50K',  N'Giao Hàng Nhanh'),
(10, 2, 3, 2, 3, N'Lê Quốc Bảo',       52, 29, 1,  0, 0, NULL,         N'Viettel Post'),
-- 2 online Đã xác nhận
(11, 2, 2, 3, 4, N'Phạm Minh Anh',      3, 35, 1,  0, 0, NULL,         N'Giao Hàng Tiết Kiệm'),
(12, 2, 2, 2, 4, N'Phạm Minh Anh',     48, 22, 1, 44, 1, 'VCHNOEL10',  N'Viettel Post'),
-- 4 đơn ONLINE Chờ xác nhận (tt = 1, id_nv = NULL, mới nhất gần giờ hiện tại)
(13, 2, 1, 3, NULL, NULL,               2, 25, 1,  0, 0, 'VCHDEC50K',  N'Giao Hàng Nhanh'),
(14, 2, 1, 2, NULL, NULL,              41, 18, 1, 28, 1, 'VCHMEGA500', N'Viettel Post'),
(15, 2, 1, 3, NULL, NULL,              45, 31, 1,  0, 0, 'VCHPRO15',   N'Giao Hàng Tiết Kiệm'),
(16, 2, 1, 2, NULL, NULL,              50, 14, 1, 39, 1, 'VCHFS150K',  N'Giao Hàng Nhanh');

DECLARE @ci INT = 1;
WHILE @ci <= 16
BEGIN
    DECLARE @c_loai TINYINT, @c_tt TINYINT, @c_pttt INT, @c_nv INT, @c_ten_nv NVARCHAR(100);
    DECLARE @c_kh_rn INT, @c_sp1 INT, @c_sl1 INT, @c_sp2 INT, @c_sl2 INT, @c_vch VARCHAR(30), @c_dvvc NVARCHAR(100);

    SELECT @c_loai = loai, @c_tt = tt, @c_pttt = pttt, @c_nv = id_nv, @c_ten_nv = ten_nv,
           @c_kh_rn = kh_rn, @c_sp1 = sp_rn1, @c_sl1 = sl1, @c_sp2 = sp_rn2, @c_sl2 = sl2,
           @c_vch = vch_code, @c_dvvc = dvvc
    FROM @td_cfg WHERE idx = @ci;

    DECLARE @c_t DATETIME = DATEADD(MINUTE, (@span_min * (@ci - 1)) / 16, @open_time);
    DECLARE @c_id_kh INT = NULL, @c_ho_ten NVARCHAR(255) = NULL, @c_sdt VARCHAR(15) = NULL, @c_dc NVARCHAR(500) = NULL;
    IF @c_kh_rn > 0
    BEGIN
        SELECT @c_id_kh = id_kh, @c_ho_ten = ho_ten, @c_sdt = sdt, @c_dc = dia_chi
        FROM @kh_pool WHERE rn = ((@c_kh_rn - 1) % @kh_count) + 1;
    END

    DECLARE @c_id_sp1 INT, @c_gia1 DECIMAL(18,0);
    SELECT @c_id_sp1 = id, @c_gia1 = gia_ban FROM @spct_pool WHERE rn = ((@c_sp1 - 1) % @spct_count) + 1;
    DECLARE @c_tong DECIMAL(18,0) = @c_gia1 * @c_sl1;

    DECLARE @c_id_sp2 INT = NULL, @c_gia2 DECIMAL(18,0) = 0;
    IF @c_sp2 > 0 AND @c_sl2 > 0
    BEGIN
        DECLARE @c_rn2 INT = ((@c_sp2 - 1) % @spct_count) + 1;
        IF @c_rn2 = (((@c_sp1 - 1) % @spct_count) + 1) SET @c_rn2 = (@c_rn2 % @spct_count) + 1;
        SELECT @c_id_sp2 = id, @c_gia2 = gia_ban FROM @spct_pool WHERE rn = @c_rn2;
        SET @c_tong = @c_tong + (@c_gia2 * @c_sl2);
    END

    DECLARE @c_id_pgg INT = NULL, @c_giam DECIMAL(18,0) = 0;
    IF @c_vch = 'VCHMEGA500' AND @c_tong >= 5000000
    BEGIN
        SET @c_id_pgg = @id_vch_mega500;
        SET @c_giam = 500000;
    END
    ELSE IF @c_vch = 'VCHPRO15' AND @c_tong >= 3500000
    BEGIN
        SET @c_id_pgg = @id_vch_pro15;
        SET @c_giam = CASE WHEN FLOOR(@c_tong * 0.15) > 500000 THEN 500000 ELSE FLOOR(@c_tong * 0.15) END;
    END
    ELSE IF @c_vch = 'VCHXMAS200' AND @c_tong >= 2500000
    BEGIN
        SET @c_id_pgg = @id_vch_xmas200;
        SET @c_giam = 200000;
    END
    ELSE IF @c_vch = 'VCHFS150K' AND @c_tong >= 2000000
    BEGIN
        SET @c_id_pgg = @id_vch_fs150;
        SET @c_giam = CASE WHEN FLOOR(@c_tong * 0.12) > 350000 THEN 350000 ELSE FLOOR(@c_tong * 0.12) END;
    END
    ELSE IF @c_vch = 'VCHEND150' AND @c_tong >= 1800000
    BEGIN
        SET @c_id_pgg = @id_vch_end150;
        SET @c_giam = 150000;
    END
    ELSE IF @c_vch = 'VCHNOEL100' AND @c_tong >= 1200000
    BEGIN
        SET @c_id_pgg = @id_vch_noel100;
        SET @c_giam = 100000;
    END
    ELSE IF @c_vch = 'VCHNOEL10' AND @c_tong >= 1000000
    BEGIN
        SET @c_id_pgg = @id_vch_noel;
        SET @c_giam = CASE WHEN FLOOR(@c_tong * 0.10) > 250000 THEN 250000 ELSE FLOOR(@c_tong * 0.10) END;
    END
    ELSE IF @c_vch = 'VCHDEC80K' AND @c_tong >= 900000
    BEGIN
        SET @c_id_pgg = @id_vch_dec80;
        SET @c_giam = 80000;
    END
    ELSE IF @c_vch = 'VCHDEC50K' AND @c_tong >= 600000
    BEGIN
        SET @c_id_pgg = @id_vch_dec50;
        SET @c_giam = 50000;
    END
    ELSE IF @c_vch = 'VCHFS30K' AND @c_tong >= 300000
    BEGIN
        SET @c_id_pgg = @id_vch_fs30;
        SET @c_giam = 30000;
    END

    DECLARE @c_ship DECIMAL(18,0) = CASE WHEN @c_loai = 1 THEN 0 WHEN @c_tong >= 2000000 THEN 0 ELSE 25000 END;
    DECLARE @c_thanh_tien DECIMAL(18,0) = @c_tong - @c_giam + @c_ship;
    DECLARE @c_ma VARCHAR(50) = CONCAT('HD', @next_hd_num);
    SET @next_hd_num += 1;
    DECLARE @c_t_upd DATETIME = CASE WHEN @c_tt = 1 THEN @c_t ELSE (CASE WHEN DATEADD(MINUTE, 5, @c_t) <= @now THEN DATEADD(MINUTE, 5, @c_t) ELSE @now END) END;

    DECLARE @c_id_hd INT;
    INSERT INTO hoa_don (
        id_nhan_vien, id_khach_hang, id_phieu_giam_gia, id_phuong_thuc_thanh_toan,
        ma_hoa_don, loai_hoa_don, tong_tien, so_tien_giam, phi_van_chuyen, thanh_tien,
        don_vi_van_chuyen, ho_ten_nguoi_nhan, sdt_nguoi_nhan, dia_chi_giao_hang,
        ngay_giao_du_kien, ngay_giao_thuc_te, ngay_tao, ngay_cap_nhat, trang_thai, id_giao_ca
    ) VALUES (
        @c_nv, @c_id_kh, @c_id_pgg, @c_pttt,
        @c_ma, @c_loai, @c_tong, @c_giam, @c_ship, @c_thanh_tien,
        CASE WHEN @c_loai = 2 THEN @c_dvvc ELSE NULL END,
        CASE WHEN @c_loai = 2 THEN @c_ho_ten ELSE NULL END,
        CASE WHEN @c_loai = 2 THEN @c_sdt ELSE NULL END,
        CASE WHEN @c_loai = 2 THEN @c_dc ELSE NULL END,
        CASE WHEN @c_loai = 2 THEN DATEADD(DAY, 3, @c_t) ELSE NULL END,
        CASE WHEN @c_loai = 2 AND @c_tt IN (5, 6) THEN @c_t_upd ELSE NULL END,
        @c_t, @c_t_upd, @c_tt, NULL
    );
    SET @c_id_hd = SCOPE_IDENTITY();

    INSERT INTO hoa_don_chi_tiet (id_hoa_don, id_san_pham_chi_tiet, so_luong, don_gia, thanh_tien, trang_thai)
    VALUES (@c_id_hd, @c_id_sp1, @c_sl1, @c_gia1, @c_gia1 * @c_sl1, 1);
    IF @c_id_sp2 IS NOT NULL
    BEGIN
        INSERT INTO hoa_don_chi_tiet (id_hoa_don, id_san_pham_chi_tiet, so_luong, don_gia, thanh_tien, trang_thai)
        VALUES (@c_id_hd, @c_id_sp2, @c_sl2, @c_gia2, @c_gia2 * @c_sl2, 1);
    END

    IF @c_loai = 1
    BEGIN
        INSERT INTO lich_su_hoa_don (id_hoa_don, nguoi_thao_tac, hanh_dong, thoi_gian, mo_ta) VALUES
        (@c_id_hd, @c_ten_nv, N'Tạo đơn hàng', @c_t, N'Tạo hóa đơn tại quầy'),
        (@c_id_hd, @c_ten_nv, N'Đã hoàn thành', @c_t_upd, N'Khách đã thanh toán, nhận hàng tại cửa hàng');

        INSERT INTO lich_su_thanh_toan (id_hoa_don, so_tien, ma_giao_dich, thoi_gian, trang_thai, mo_ta, nguoi_nhan, id_phuong_thuc_thanh_toan)
        VALUES (
            @c_id_hd, @c_thanh_tien,
            CASE WHEN @c_pttt = 2 THEN CONCAT('FT', CONVERT(VARCHAR(8), @today, 112), RIGHT('00' + CAST(@ci AS VARCHAR(4)), 2)) ELSE NULL END,
            @c_t_upd, 1,
            CASE WHEN @c_pttt = 2 THEN N'Chuyển khoản tại quầy' ELSE N'Thanh toán tiền mặt tại quầy' END,
            @c_ten_nv, @c_pttt
        );
    END
    ELSE
    BEGIN
        INSERT INTO lich_su_hoa_don (id_hoa_don, nguoi_thao_tac, hanh_dong, thoi_gian, mo_ta)
        VALUES (@c_id_hd, N'Khách hàng', N'Tạo đơn hàng', @c_t, N'Khách đặt hàng online');

        IF @c_tt >= 2
            INSERT INTO lich_su_hoa_don (id_hoa_don, nguoi_thao_tac, hanh_dong, thoi_gian, mo_ta)
            VALUES (@c_id_hd, @c_ten_nv, N'Đã xác nhận', @c_t_upd, N'Nhân viên xác nhận đơn hàng');
        IF @c_tt >= 3
            INSERT INTO lich_su_hoa_don (id_hoa_don, nguoi_thao_tac, hanh_dong, thoi_gian, mo_ta)
            VALUES (@c_id_hd, @c_ten_nv, N'Chờ giao hàng', @c_t_upd, N'Đã đóng gói và bàn giao cho đơn vị vận chuyển');
        IF @c_tt >= 4
            INSERT INTO lich_su_hoa_don (id_hoa_don, nguoi_thao_tac, hanh_dong, thoi_gian, mo_ta)
            VALUES (@c_id_hd, @c_ten_nv, N'Đang giao hàng', @c_t_upd, N'Đơn vị vận chuyển đang giao hàng tới khách');
        IF @c_tt >= 5
            INSERT INTO lich_su_hoa_don (id_hoa_don, nguoi_thao_tac, hanh_dong, thoi_gian, mo_ta)
            VALUES (@c_id_hd, @c_ten_nv, N'Đã giao hàng', @c_t_upd, N'Giao hàng thành công tới khách hàng');
        IF @c_tt = 6
            INSERT INTO lich_su_hoa_don (id_hoa_don, nguoi_thao_tac, hanh_dong, thoi_gian, mo_ta)
            VALUES (@c_id_hd, @c_ten_nv, N'Đã hoàn thành', @c_t_upd, N'Đơn hàng hoàn thành');

        IF @c_pttt = 2 OR @c_tt = 6
        BEGIN
            INSERT INTO lich_su_thanh_toan (id_hoa_don, so_tien, ma_giao_dich, thoi_gian, trang_thai, mo_ta, nguoi_nhan, id_phuong_thuc_thanh_toan)
            VALUES (
                @c_id_hd, @c_thanh_tien,
                CASE WHEN @c_pttt = 2 THEN CONCAT('VNP', CONVERT(VARCHAR(8), @today, 112), RIGHT('00' + CAST(@ci AS VARCHAR(4)), 2)) ELSE NULL END,
                @c_t_upd, 1,
                CASE WHEN @c_pttt = 2 THEN N'Thanh toán chuyển khoản online' ELSE N'Thu hộ COD khi giao hàng' END,
                ISNULL(@c_ten_nv, N'Hệ thống'), @c_pttt
            );
        END
    END

    SET @ci += 1;
END;

-- =================================================================
-- 8. ĐỒNG BỘ SỐ LƯỢNG ĐÃ DÙNG CHO CÁC PHIẾU GIẢM GIÁ
-- =================================================================
UPDATE phieu_giam_gia
SET so_luong_da_dung = (
    SELECT COUNT(*)
    FROM hoa_don
    WHERE id_phieu_giam_gia = phieu_giam_gia.id
      AND trang_thai <> 0
)
WHERE ma_phieu IN (
    'VCHNOEL10', 'VCHDEC50K', 'VCHXMAS200', 'VCHFS150K',
    'VCHFS30K', 'VCHDEC80K', 'VCHNOEL100', 'VCHEND150', 'VCHPRO15', 'VCHMEGA500',
    'VCHVIP300', 'VCHTHAN100', 'VCHSN200K', 'VCHVIP20P',
    'VCHNEW2027', 'VCHTET2027', 'VCHXUAN150', 'VCHVIPTET'
);

COMMIT TRAN;
PRINT N'Hoàn tất làm mới dữ liệu chuẩn sạch & phong phú đến ngày ' + CONVERT(VARCHAR(10), @today, 103) + N'!';
GO
