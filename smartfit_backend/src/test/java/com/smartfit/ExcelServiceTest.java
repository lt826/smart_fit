package com.smartfit;

import com.smartfit.entity.Member;
import com.smartfit.entity.User;
import com.smartfit.mapper.MemberMapper;
import com.smartfit.mapper.UserMapper;
import com.smartfit.service.ExcelService;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Excel导入导出测试:模板生成/导入校验与建号/重复跳过
 */
@SpringBootTest
class ExcelServiceTest {

    @Autowired
    private ExcelService excelService;
    @Autowired
    private UserMapper userMapper;
    @Autowired
    private MemberMapper memberMapper;

    private byte[] xlsx(String[][] rows) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("t");
            for (String[] row : rows) {
                Row r = sheet.createRow(sheet.getLastRowNum() + 1);
                for (int i = 0; i < row.length; i++) {
                    r.createCell(i).setCellValue(row[i]);
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            return out.toByteArray();
        }
    }

    @Test
    void templateAndExportNotEmpty() {
        byte[] tpl = excelService.userImportTemplate();
        assertTrue(tpl.length > 1000, "模板应为有效xlsx");
        byte[] users = excelService.exportUsers(null, null, null);
        assertTrue(users.length > 1000, "用户导出应为有效xlsx");
    }

    @Test
    @Transactional
    void importUsersCreatesAndSkips() throws Exception {
        byte[] file = xlsx(new String[][]{
                {"用户名(必填)", "昵称", "手机号(必填)", "角色"},
                {"excel_new_01", "表格会员一", "13877770001", "会员"},
                {"excel_new_02", "表格教练", "13877770002", "教练"},
                {"admin", "撞用户名", "13877770003", "会员"},
                {"excel_new_04", "撞手机号", "13800000001", "会员"},
                {"", "缺用户名", "13877770005", "会员"},
                {"excel_new_06", "角色非法", "13877770006", "管理员"},
        });
        Map<String, Object> result = excelService.importUsers(
                new MockMultipartFile("file", "t.xlsx",
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", file));

        assertEquals(2, ((Number) result.get("created")).intValue());
        List<Map<String, String>> skipped = (List<Map<String, String>>) result.get("skipped");
        assertEquals(4, skipped.size(), "应跳过4行(重名/撞手机号/缺用户名/角色非法)");

        User m1 = userMapper.selectOne(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<User>()
                .eq(User::getUsername, "excel_new_01"));
        assertNotNull(m1);
        assertEquals("member", m1.getRole());
        Member memberRow = memberMapper.selectById(m1.getId());
        assertNotNull(memberRow, "会员应建member扩展行");

        User c1 = userMapper.selectOne(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<User>()
                .eq(User::getUsername, "excel_new_02"));
        assertNotNull(c1);
        assertEquals("coach", c1.getRole());
    }
}
