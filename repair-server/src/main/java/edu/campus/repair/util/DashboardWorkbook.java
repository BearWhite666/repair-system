package edu.campus.repair.util;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** 将受限工单投影生成 Excel 或 CSV；无宏、公式、外部关系或第三方依赖。 */
public final class DashboardWorkbook {
    private static final String DOC = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private static final String PKG = "http://schemas.openxmlformats.org/package/2006/relationships";
    private static final String MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";

    private DashboardWorkbook() { }

    /** Excel 单元格显式标记 inlineStr，编号不会失去前导零或被作为公式执行。 */
    public static byte[] encode(List<List<String>> rows, String format) {
        if ("csv".equals(format)) {
            return rows.stream().map(row -> row.stream().map(SpreadsheetText::csv).collect(Collectors.joining(",")))
                    .collect(Collectors.joining("\r\n", "\uFEFF", "\r\n")).getBytes(StandardCharsets.UTF_8);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            entry(zip, "[Content_Types].xml", """
                    <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                    <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                    <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
                    <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
                    </Types>""");
            entry(zip, "_rels/.rels", relationship("officeDocument", "xl/workbook.xml"));
            entry(zip, "xl/_rels/workbook.xml.rels", relationship("worksheet", "worksheets/sheet1.xml"));
            entry(zip, "xl/workbook.xml", "<workbook xmlns=\"" + MAIN + "\" xmlns:r=\"" + DOC
                    + "\"><sheets><sheet name=\"筛选工单\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
            zip.putNextEntry(new ZipEntry("xl/worksheets/sheet1.xml"));
            zip.write(("<worksheet xmlns=\"" + MAIN + "\"><sheetData>").getBytes(StandardCharsets.UTF_8));
            int row = 0;
            for (List<String> fields : rows) {
                StringBuilder xml = new StringBuilder("<row r=\"").append(++row).append("\">");
                for (int j = 0; j < fields.size(); j++) {
                    xml.append("<c r=\"").append((char) ('A' + j)).append(row).append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                            .append(escape(fields.get(j))).append("</t></is></c>");
                }
                zip.write(xml.append("</row>").toString().getBytes(StandardCharsets.UTF_8));
            }
            zip.write("</sheetData></worksheet>".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        return out.toByteArray();
    }

    /** 固定的单一包内部关系，用户不能影响 Target。 */
    private static String relationship(String kind, String target) {
        return "<Relationships xmlns=\"" + PKG + "\"><Relationship Id=\"rId1\" Type=\"" + DOC + "/" + kind
                + "\" Target=\"" + target + "\"/></Relationships>";
    }

    /** 只允许有效 XML 1.0 字符及转义后的文本。 */
    private static String escape(String value) {
        StringBuilder clean = new StringBuilder();
        value.codePoints().filter(c -> c == 9 || c == 10 || c == 13 || (c >= 32 && c <= 0xd7ff)
                || (c >= 0xe000 && c <= 0xfffd) || (c >= 0x10000 && c <= 0x10ffff)).forEach(clean::appendCodePoint);
        return clean.toString().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** 写入命名固定的 UTF-8 包成员。 */
    private static void entry(ZipOutputStream zip, String name, String xml) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(xml.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
