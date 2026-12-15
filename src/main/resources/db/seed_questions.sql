USE maze_trivia_db;

-- Xóa dữ liệu cũ để nạp bộ 40 câu hỏi phân bổ chuẩn: 14 Dễ - 14 Trung bình dễ - 12 Khó
TRUNCATE TABLE questions;

INSERT INTO questions (content, opt_a, opt_b, opt_c, opt_d, correct_opt, difficulty) VALUES
-- ====================================================================================================
-- NHÓM 1: 14 CÂU DỄ (EASY) - Kiến thức căn bản, định nghĩa trực quan
-- ====================================================================================================
('Mô hình truyền thông Multicast là gì?', 'Gửi dữ liệu từ 1 máy đến 1 máy duy nhất (1-1)', 'Gửi dữ liệu từ 1 máy đến tất cả các máy trong mạng LAN', 'Gửi dữ liệu từ 1 máy đến một nhóm máy đã đăng ký nhận (1-Nhiều)', 'Truyền dữ liệu qua sóng radio không dây', 'C', 'EASY'),
('Địa chỉ IPv4 dành riêng cho mạng Multicast thuộc lớp mạng nào?', 'Lớp A', 'Lớp B', 'Lớp C', 'Lớp D', 'D', 'EASY'),
('Dải địa chỉ IP Multicast của IPv4 nằm trong khoảng nào sau đây?', '10.0.0.0 – 10.255.255.255', '192.168.1.0 – 192.168.1.255', '224.0.0.0 – 239.255.255.255', '240.0.0.0 – 255.255.255.255', 'C', 'EASY'),
('Bốn bit đầu tiên trong biểu diễn nhị phân của mọi địa chỉ IPv4 Multicast luôn là gì?', '0110', '1010', '1110', '1100', 'C', 'EASY'),
('Trong một gói tin Multicast gửi đi, địa chỉ IP nguồn (Source IP) luôn là gì?', 'Địa chỉ IP Unicast của chính máy gửi', 'Địa chỉ IP Multicast của nhóm', 'Địa chỉ Broadcast 255.255.255.255', 'Địa chỉ Default Gateway của router', 'A', 'EASY'),
('Giao thức IGMP (Internet Group Management Protocol) hoạt động giữa các thiết bị nào?', 'Giữa máy trạm (Host) và Router kết nối trực tiếp trong mạng cục bộ', 'Giữa hai Router lõi trên mạng Internet', 'Giữa Web Server và Database Server', 'Giữa hai máy tính kết nối Bluetooth', 'A', 'EASY'),
('Lệnh toàn cục nào bắt buộc phải bật trên Router Cisco để bắt đầu định tuyến Multicast?', 'ip multicast-routing', 'router pim enable', 'start multicast service', 'ip igmp run', 'A', 'EASY'),
('Trong Java, lớp nào có sẵn trong gói java.net được dùng chuyên biệt cho lập trình Multicast?', 'java.net.Socket', 'java.net.ServerSocket', 'java.net.MulticastSocket', 'java.net.DatagramChannelPool', 'C', 'EASY'),
('Lớp MulticastSocket trong Java hoạt động trên nền giao thức tầng giao vận nào?', 'TCP (Transmission Control Protocol)', 'UDP (User Datagram Protocol)', 'HTTP (Hypertext Transfer Protocol)', 'ICMP (Internet Control Message Protocol)', 'B', 'EASY'),
('Phương thức nào của lớp MulticastSocket dùng để đăng ký máy nhận gia nhập vào một nhóm?', 'socket.connectGroup(address)', 'socket.joinGroup(address)', 'socket.subscribe(address)', 'socket.openGroup(address)', 'B', 'EASY'),
('Khi không muốn nhận dữ liệu từ nhóm Multicast nữa, ta gọi phương thức nào?', 'socket.exit()', 'socket.stop()', 'socket.leaveGroup(address)', 'socket.disconnect()', 'C', 'EASY'),
('Trong Java, dữ liệu gửi và nhận qua MulticastSocket được đóng gói vào đối tượng nào?', 'DatagramPacket', 'FileStream', 'StringPacket', 'ByteBufferStream', 'A', 'EASY'),
('Bộ lọc (Filter) nào trên Wireshark giúp bắt nhanh bản tin IGMP và gói tin UDP cổng 5000 trong bài demo?', 'http || dns', 'igmp || udp.port == 5000', 'tcp.port == 80', 'arp || icmp', 'B', 'EASY'),
('Sau khi truyền nhận xong dữ liệu, lệnh nào dùng để giải phóng cổng và tài nguyên socket?', 'socket.close()', 'socket.kill()', 'socket.free()', 'socket.finish()', 'A', 'EASY'),

-- ====================================================================================================
-- NHÓM 2: 14 CÂU TRUNG BÌNH DỄ (MEDIUM) - Cơ chế hoạt động & Quy trình gửi/nhận
-- ====================================================================================================
('Dải địa chỉ Multicast Link-Local (224.0.0.0/24) có đặc tính kỹ thuật nào?', 'Được định tuyến tự do ra mạng Internet toàn cầu', 'Chỉ hoạt động nội bộ trong phân đoạn mạng cục bộ và router không chuyển tiếp ra ngoài', 'Dành riêng cho máy chủ Oracle WebLogic cluster', 'Tự động cấp phát IP động cho máy trạm', 'B', 'MEDIUM'),
('Dải địa chỉ Multicast nào được quy định dùng nội bộ trong doanh nghiệp (Administratively Scoped)?', '224.0.0.0/8', '232.0.0.0/8', '239.0.0.0/8', '224.0.1.0/24', 'C', 'MEDIUM'),
('Tiền tố địa chỉ MAC cố định nào được sử dụng để ánh xạ địa chỉ IP Multicast IPv4 sang Layer 2?', 'FF:FF:FF', '01:00:5E', '00:0C:29', '01:80:C2', 'B', 'MEDIUM'),
('Tính năng IGMP Snooping trên Switch Layer 2 giải quyết vấn đề gì?', 'Ngăn chặn switch làm tràn (flood) gói tin multicast sang các port không có máy nhận', 'Mã hóa dữ liệu gói tin trước khi ra cổng switch', 'Tự động nâng giá trị TTL của gói tin mạng', 'Thay thế hoàn toàn chức năng của Router mạng', 'A', 'MEDIUM'),
('Phiên bản IGMP nào lần đầu tiên bổ sung bản tin Leave Group giúp giảm thời gian chờ rời nhóm?', 'IGMPv1', 'IGMPv2', 'IGMPv3', 'IGMPv4', 'B', 'MEDIUM'),
('Trong định tuyến Multicast, thuật toán RPF (Reverse Path Forwarding) nhằm mục đích chính gì?', 'Chống hình thành vòng lặp gói tin (loop prevention)', 'Tăng tốc độ mã hóa dữ liệu', 'Đo khoảng cách cáp mạng giữa các router', 'Chia đều băng thông mạng cho tất cả máy con', 'A', 'MEDIUM'),
('Trong mô hình PIM Sparse Mode (PIM-SM), vai trò cốt lõi của Rendezvous Point (RP) là gì?', 'Lưu trữ cơ sở dữ liệu MySQL của toàn mạng', 'Đóng vai trò điểm hẹn chung để nguồn phát và bên nhận tìm thấy nhau ban đầu', 'Là switch tổng quản lý toàn bộ địa chỉ MAC', 'Tự động ngắt kết nối các máy tải quá nhiều dữ liệu', 'B', 'MEDIUM'),
('Ký hiệu (*, G) và (S, G) trong bảng định tuyến Multicast biểu diễn hai loại cây phân phối nào?', '(*, G) là Shared Tree (gốc tại RP); (S, G) là Source Tree (gốc tại nguồn)', '(*, G) là Source Tree; (S, G) là Shared Tree', '(*, G) là mạng LAN; (S, G) là mạng Internet', '(*, G) là giao thức IGMP; (S, G) là giao thức PIM', 'A', 'MEDIUM'),
('Tại sao MulticastSocket trong Java mặc định luôn bật tùy chọn chia sẻ cổng (SO_REUSEADDR)?', 'Để gói tin không bị chặn bởi tường lửa Windows', 'Để nhiều ứng dụng/tiến trình trên cùng một máy có thể bind vào chung một cổng Multicast', 'Để tự động sửa lỗi mất gói tin của mạng', 'Để tăng kích thước tối đa của gói tin lên gấp đôi', 'B', 'MEDIUM'),
('Nếu thiết lập socket.setTimeToLive(1), gói tin phát ra sẽ có phạm vi truyền như thế nào?', 'Chỉ đi trong mạng LAN cục bộ và bị router đầu tiên chặn lại không chuyển tiếp', 'Đi qua được tối đa 10 router trên Internet', 'Chỉ gửi được cho chính máy mình chạy chương trình', 'Tồn tại vĩnh viễn trên đường truyền', 'A', 'MEDIUM'),
('Một chương trình muốn GỬI dữ liệu Multicast thì có bắt buộc phải gọi joinGroup() trước không?', 'Bắt buộc, nếu không sẽ bị lỗi SocketException', 'Không bắt buộc, chỉ cần đóng gói DatagramPacket trỏ đến IP nhóm và gọi socket.send()', 'Bắt buộc trên Linux, không bắt buộc trên Windows', 'Chỉ bắt buộc nếu dữ liệu gửi đi là hình ảnh hoặc video', 'B', 'MEDIUM'),
('Phương thức socket.receive(packet) trong lập trình Multicast Java hoạt động theo cơ chế nào?', 'Non-blocking (trả về null ngay nếu chưa có dữ liệu đến)', 'Blocking (chặn luồng thực thi cho tới khi nhận được gói tin hoặc hết thời gian timeout)', 'Asynchronous (kích hoạt hàm callback ở luồng khác)', 'Tự động gửi thông báo lỗi nếu sau 1 giây chưa có tin nhắn', 'B', 'MEDIUM'),
('Khi một máy nhận trong Java gọi hàm joinGroup(), bản tin nào sẽ được gửi ra và bắt được trên Wireshark?', 'Bản tin IGMP Membership Report', 'Bản tin TCP SYN Handshake', 'Bản tin ARP Request', 'Bản tin DHCP Discover', 'A', 'MEDIUM'),
('Lệnh CLI nào trên Router Cisco giúp quản trị viên xem bảng định tuyến Multicast?', 'show ip mroute', 'show running-config interface', 'ping 127.0.0.1', 'traceroute google.com', 'A', 'MEDIUM'),

-- ====================================================================================================
-- NHÓM 3: 12 CÂU KHÓ (HARD) - Troubleshooting Cisco, Phân tích gói tin & Tối ưu hệ thống
-- ====================================================================================================
('Do cơ chế ánh xạ 23 bit vào địa chỉ MAC Layer 2, có bao nhiêu địa chỉ IP Multicast bị trùng chung 1 địa chỉ MAC?', '8 địa chỉ', '16 địa chỉ', '32 địa chỉ', '64 địa chỉ', 'C', 'HARD'),
('Router xác định kiểm tra RPF thành công (RPF Pass) đối với một gói tin Multicast khi nào?', 'Khi gói tin đến từ interface mà bảng Unicast sẽ dùng để đi ngược về nguồn phát', 'Khi gói tin có giá trị TTL bằng đúng 255', 'Khi địa chỉ MAC của gói tin trùng khớp với Default Gateway', 'Khi láng giềng PIM gửi gói tin có địa chỉ IP thấp nhất', 'A', 'HARD'),
('Điều gì sẽ xảy ra nếu một gói tin Multicast không vượt qua được bước kiểm tra RPF trên Router?', 'Gói tin bị router hủy (drop) ngay lập tức để ngăn ngừa vòng lặp mạng', 'Router gửi thông báo ICMP Unreachable về máy nguồn', 'Router chuyển tiếp gói tin sang hàng đợi ưu tiên thấp', 'Router tự động chuyển gói tin thành Unicast gửi tiếp', 'A', 'HARD'),
('Lệnh nào trên Router Cisco cho biết tổng số lượng gói tin bị loại bỏ do lỗi kiểm tra RPF thất bại?', 'show ip route summary', 'show ip mroute count', 'show ip interface brief', 'show ip igmp statistics', 'B', 'HARD'),
('Nếu kết quả "show ip rpf" cho thấy kiểm tra RPF thất bại và bạn không muốn thay đổi bảng định tuyến Unicast, giải pháp cấu hình nào là tối ưu nhất?', 'Cấu hình tuyến tĩnh Multicast bằng lệnh ip mroute', 'Khởi động lại toàn bộ router', 'Tắt tính năng Multicast trên router', 'Giảm MTU của cổng mạng', 'A', 'HARD'),
('Khi có nhiều tuyến đường Unicast đồng chi phí (ECMP) quay về nguồn, router Cisco sẽ chọn cổng RPF kết nối với láng giềng PIM nào?', 'Láng giềng có địa chỉ IP thấp nhất', 'Láng giềng có địa chỉ IP cao nhất', 'Láng giềng có thời gian uptime lâu nhất', 'Láng giềng gửi bản tin Hello đầu tiên', 'B', 'HARD'),
('Trong bảng định tuyến Multicast (show ip mroute), cờ nào (Flag) biểu thị gói tin đang đi trên Source Tree (SPT) thay vì Shared Tree?', 'Cờ D (Dense)', 'Cờ S (Sparse)', 'Cờ T (SPT-bit)', 'Cờ C (Connected)', 'C', 'HARD'),
('Cơ chế PIM Assert được kích hoạt khi nào trên một phân đoạn mạng chia sẻ (Multi-access segment)?', 'Khi hai hoặc nhiều router cùng chuyển tiếp cùng một luồng dữ liệu Multicast vào phân đoạn mạng', 'Khi router bị mất kết nối tới Rendezvous Point', 'Khi có máy trạm gửi bản tin IGMP Leave Group', 'Khi router nhận được gói tin có TTL = 0', 'A', 'HARD'),
('Trong quá trình thương lượng PIM Assert, tiêu chí nào được router so sánh đầu tiên để chọn Assert Winner?', 'Địa chỉ IP của interface (IP cao hơn thắng)', 'Giá trị Administrative Distance (AD thấp hơn thắng)', 'Metric của giao thức định tuyến Unicast', 'Số lượng láng giềng PIM trên cổng', 'B', 'HARD'),
('Nếu giá trị Administrative Distance (AD) bằng nhau giữa các bảng định tuyến, Cisco IOS sẽ ưu tiên nguồn thông tin RPF nào cao nhất?', 'Static mroute', 'DVMRP mroute', 'BGP Multiprotocol (MBGP)', 'Bảng định tuyến Unicast', 'A', 'HARD'),
('Lệnh cấu hình nào trên Interface của Router Cisco được dùng để lọc và ngăn chặn các nhóm Multicast xác định đi qua cổng đó?', 'ip multicast boundary', 'ip pim dense-mode', 'ip igmp join-group', 'ip nat inside', 'A', 'HARD'),
('Tại sao khi chạy lệnh "debug ip mpacket" trong môi trường sản xuất, quản trị viên bắt buộc phải cấu hình "no logging console" và dùng bộ đệm?', 'Vì debug multicast kích hoạt process switching làm CPU router tăng vọt gây treo thiết bị nếu in ra console', 'Vì lệnh này tự động khởi động lại giao thức PIM', 'Vì console không hỗ trợ hiển thị địa chỉ IP lớp D', 'Vì gói tin debug sẽ bị gửi ngược vào mạng gây bão broadcast', 'A', 'HARD')
;
