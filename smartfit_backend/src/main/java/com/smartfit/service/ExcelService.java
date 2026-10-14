package com.smartfit.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smartfit.common.exception.BusinessException;
import com.smartfit.common.exception.ErrorCode;
import com.smartfit.entity.Booking;
import com.smartfit.entity.Coach;
import com.smartfit.entity.Member;
import com.smartfit.entity.Resource;
import com.smartfit.entity.TimeSlot;
import com.smartfit.entity.User;
import com.smartfit.mapper.BookingMapper;
import com.smartfit.mapper.CoachMapper;
import com.smartfit.mapper.MemberMapper;
import com.smartfit.mapper.ResourceMapper;
import com.smartfit.mapper.TimeSlotMapper;
import com.smartfit.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Excel导入导出(管理端,Apache POI):
 * 用户列表导出 / 用户批量导入(模板校验+去重+逐行结果) / 预约流水导出
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExcelService {

    private final UserMapper userMapper;
    private final MemberMapper memberMapper;
    private final CoachMapper coachMapper;
    private final BookingMapper bookingMapper;
    private final TimeSlotMapper timeSlotMapper;
    private final ResourceMapper resourceMapper;
    private final PasswordEncoder passwordEncoder;

    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String DEFAULT_PASSWORD = "123456";

    /* ==================== 用户导出 ==================== */

    /** 导出用户列表(与列表页同条件),返回xlsx字节 */
    public byte[] exportUsers(String role, Integer status, String keyword) {
        LambdaQueryWrapper<User> qw = new LambdaQueryWrapper<User>()
                .eq(role != null && !role.isEmpty(), User::getRole, role)
                .eq(status != null, User::getStatus, status);
        if (keyword != null && !keyword.isEmpty()) {
            qw.and(w -> w.like(User::getUsername, keyword).or().like(User::getNickname, keyword));
        }
        List<User> users = userMapper.selectList(qw);
        Map<Long, Member> members = new HashMap<>();
        Map<Long, Coach> coaches = new HashMap<>();
        if (!users.isEmpty()) {
            List<Long> ids = users.stream().map(User::getId).toList();
            memberMapper.selectBatchIds(ids).forEach(m -> members.put(m.getUserId(), m));
            coachMapper.selectBatchIds(ids).forEach(c -> coaches.put(c.getUserId(), c));
        }
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("用户列表");
            String[] headers = {"用户ID", "用户名", "昵称", "手机号", "角色", "状态",
                    "会员等级", "信用分", "教练专长", "教练评分(10分制)", "注册时间"};
            CellStyle headStyle = boldStyle(wb);
            Row head = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                Cell c = head.createCell(i);
                c.setCellValue(headers[i]);
                c.setCellStyle(headStyle);
                sheet.setColumnWidth(i, 4200);
            }
            int r = 1;
            for (User u : users) {
                Row row = sheet.createRow(r++);
                row.createCell(0).setCellValue(u.getId());
                row.createCell(1).setCellValue(u.getUsername());
                row.createCell(2).setCellValue(u.getNickname());
                row.createCell(3).setCellValue(u.getPhone());
                row.createCell(4).setCellValue(roleText(u.getRole()));
                row.createCell(5).setCellValue(u.getStatus() != null && u.getStatus() == 1 ? "正常" : "禁用");
                Member m = members.get(u.getId());
                if (m != null) {
                    row.createCell(6).setCellValue(m.getLevel() != null && m.getLevel() == 1 ? "VIP" : "普通");
                    row.createCell(7).setCellValue(m.getCreditScore() != null ? m.getCreditScore() : 100);
                }
                Coach c = coaches.get(u.getId());
                if (c != null) {
                    row.createCell(8).setCellValue(c.getSpecialty() == null ? "" : c.getSpecialty());
                    row.createCell(9).setCellValue(c.getAvgScore() == null ? "" : c.getAvgScore().toPlainString());
                }
                row.createCell(10).setCellValue(u.getCreatedAt() != null ? u.getCreatedAt().format(DTF) : "");
            }
            return toBytes(wb);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "生成Excel失败");
        }
    }

    /* ==================== 用户导入 ==================== */

    /**
     * 批量导入用户:列=用户名(必填),昵称,手机号(必填),角色(会员|教练)
     * 校验:必填/角色合法/用户名手机号不与库内及文件内重复;密码统一123456
     */
    @Transactional
    public Map<String, Object> importUsers(MultipartFile file) {
        List<List<String>> rows = readSheet(file, 4);
        if (rows.size() <= 1) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "模板无数据行(首行为表头)");
        }
        Set<String> seenNames = new HashSet<>();
        Set<String> seenPhones = new HashSet<>();
        Set<String> dbNames = new HashSet<>();
        Set<String> dbPhones = new HashSet<>();
        userMapper.selectList(null).forEach(u -> {
            dbNames.add(u.getUsername());
            if (u.getPhone() != null) dbPhones.add(u.getPhone());
        });
        String hash = passwordEncoder.encode(DEFAULT_PASSWORD);
        int created = 0;
        List<Map<String, String>> skipped = new ArrayList<>();
        for (int i = 1; i < rows.size(); i++) {
            List<String> row = rows.get(i);
            String username = val(row, 0), nickname = val(row, 1), phone = val(row, 2), role = val(row, 3);
            int line = i + 1;
            String reason = null;
            if (username == null || phone == null) {
                reason = "用户名或手机号为空";
            } else if (role != null && !role.isEmpty() && !"会员".equals(role) && !"教练".equals(role)) {
                reason = "角色仅支持 会员/教练";
            } else if (dbNames.contains(username) || !seenNames.add(username)) {
                reason = "用户名已存在";
            } else if (dbPhones.contains(phone) || !seenPhones.add(phone)) {
                reason = "手机号已存在";
            }
            if (reason != null) {
                skipped.add(Map.of("line", String.valueOf(line), "username", username == null ? "" : username, "reason", reason));
                continue;
            }
            String realRole = "教练".equals(role) ? "coach" : "member";
            User u = new User();
            u.setUsername(username);
            u.setPasswordHash(hash);
            u.setPhone(phone);
            u.setNickname(nickname == null || nickname.isEmpty() ? username : nickname);
            u.setRole(realRole);
            u.setStatus(1);
            userMapper.insert(u);
            if ("member".equals(realRole)) {
                Member m = new Member();
                m.setUserId(u.getId());
                m.setLevel(0);
                m.setBalance(java.math.BigDecimal.ZERO);
                m.setCreditScore(100);
                memberMapper.insert(m);
            } else {
                Coach c = new Coach();
                c.setUserId(u.getId());
                c.setTier(0);
                coachMapper.insert(c);
            }
            created++;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("created", created);
        out.put("skipped", skipped);
        return out;
    }

    /** 导入模板(表头+示例行) */
    public byte[] userImportTemplate() {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("用户导入模板");
            CellStyle headStyle = boldStyle(wb);
            Row head = sheet.createRow(0);
            String[] headers = {"用户名(必填)", "昵称(默认同用户名)", "手机号(必填)", "角色(会员/教练,默认会员)"};
            for (int i = 0; i < headers.length; i++) {
                Cell c = head.createCell(i);
                c.setCellValue(headers[i]);
                c.setCellStyle(headStyle);
                sheet.setColumnWidth(i, 5200);
            }
            Row demo = sheet.createRow(1);
            demo.createCell(0).setCellValue("new_member_01");
            demo.createCell(1).setCellValue("示例会员");
            demo.createCell(2).setCellValue("13800009901");
            demo.createCell(3).setCellValue("会员");
            return toBytes(wb);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "生成模板失败");
        }
    }

    /* ==================== 预约流水导出 ==================== */

    public byte[] exportBookings() {
        List<Booking> bookings = bookingMapper.selectList(new LambdaQueryWrapper<Booking>()
                .orderByDesc(Booking::getCreatedAt).last("limit 5000"));
        Map<Long, TimeSlot> slots = new HashMap<>();
        timeSlotMapper.selectList(null).forEach(s -> slots.put(s.getId(), s));
        Map<Long, Resource> resources = new HashMap<>();
        resourceMapper.selectList(null).forEach(r -> resources.put(r.getId(), r));
        Map<Long, User> users = new HashMap<>();
        if (!bookings.isEmpty()) {
            userMapper.selectBatchIds(bookings.stream().map(Booking::getMemberId).distinct().toList())
                    .forEach(u -> users.put(u.getId(), u));
        }
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("预约流水");
            CellStyle headStyle = boldStyle(wb);
            String[] headers = {"单号", "会员", "课程/场地", "类型", "开始时间", "状态", "实付(元)", "场地号", "下单时间"};
            Row head = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                Cell c = head.createCell(i);
                c.setCellValue(headers[i]);
                c.setCellStyle(headStyle);
                sheet.setColumnWidth(i, 4600);
            }
            int r = 1;
            for (Booking b : bookings) {
                Row row = sheet.createRow(r++);
                TimeSlot s = slots.get(b.getSlotId());
                Resource res = s == null ? null : resources.get(s.getResourceId());
                row.createCell(0).setCellValue(b.getBookingNo());
                User u = users.get(b.getMemberId());
                row.createCell(1).setCellValue(u != null ? u.getNickname() : String.valueOf(b.getMemberId()));
                row.createCell(2).setCellValue(res != null ? res.getName() : "");
                row.createCell(3).setCellValue(res == null ? "" :
                        ("group".equals(res.getType()) ? "团课" : "pt".equals(res.getType()) ? "私教" : "场地"));
                row.createCell(4).setCellValue(s != null ? s.getStartTime().format(DTF) : "");
                row.createCell(5).setCellValue(bookingStatusText(b.getStatus()));
                row.createCell(6).setCellValue(b.getPayAmount() != null ? b.getPayAmount().doubleValue() : 0);
                row.createCell(7).setCellValue(b.getCourtNo() != null ? b.getCourtNo() + "号" : "");
                row.createCell(8).setCellValue(b.getCreatedAt() != null ? b.getCreatedAt().format(DTF) : "");
            }
            return toBytes(wb);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "生成Excel失败");
        }
    }

    /* ==================== 工具 ==================== */

    private String roleText(String role) {
        return "admin".equals(role) ? "管理员" : "coach".equals(role) ? "教练" : "会员";
    }

    private String bookingStatusText(String status) {
        return switch (status == null ? "" : status) {
            case "PENDING_PAY" -> "待支付";
            case "PENDING_AUDIT" -> "待确认";
            case "CONFIRMED" -> "已确认";
            case "COMPLETED" -> "已完成";
            case "CANCELLED" -> "已取消";
            case "REJECTED" -> "已驳回";
            case "NOSHOW" -> "已爽约";
            default -> status;
        };
    }

    private CellStyle boldStyle(Workbook wb) {
        Font font = wb.createFont();
        font.setBold(true);
        CellStyle style = wb.createCellStyle();
        style.setFont(font);
        return style;
    }

    private byte[] toBytes(Workbook wb) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        wb.write(out);
        return out.toByteArray();
    }

    /** 读取首个Sheet全部行为字符串(空→null) */
    private List<List<String>> readSheet(MultipartFile file, int expectCols) {
        try (Workbook wb = new XSSFWorkbook(file.getInputStream())) {
            Sheet sheet = wb.getSheetAt(0);
            List<List<String>> rows = new ArrayList<>();
            for (Row row : sheet) {
                List<String> cells = new ArrayList<>();
                for (int i = 0; i < expectCols; i++) {
                    Cell cell = row.getCell(i);
                    String v = null;
                    if (cell != null) {
                        v = switch (cell.getCellType()) {
                            case STRING -> cell.getStringCellValue().trim();
                            case NUMERIC -> {
                                double d = cell.getNumericCellValue();
                                if (d == Math.floor(d) && !Double.isInfinite(d)) {
                                    yield String.valueOf((long) d);
                                }
                                yield String.valueOf(d);
                            }
                            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
                            default -> null;
                        };
                        if (v != null && v.isEmpty()) v = null;
                    }
                    cells.add(v);
                }
                rows.add(cells);
            }
            return rows;
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "Excel解析失败,请使用提供的模板(xlsx)");
        }
    }

    private String val(List<String> row, int i) {
        return i < row.size() ? row.get(i) : null;
    }
}
