package edu.campus.repair.util;

/** 导出表格的共享 CSV 文本转义，阻止不可信文本被当作公式。 */
public final class SpreadsheetText {
    private SpreadsheetText() { }

    /** 先检测忽略前导空白后的公式字符，再进行 RFC 4180 引号转义。 */
    public static String csv(String value) {
        String clean = value == null ? "" : value;
        String trimmed = clean.stripLeading();
        if ((!trimmed.isEmpty() && "=+-@".indexOf(trimmed.charAt(0)) >= 0)
                || (!clean.isEmpty() && "\t\r\n".indexOf(clean.charAt(0)) >= 0)) {
            clean = "'" + clean;
        }
        return "\"" + clean.replace("\"", "\"\"") + "\"";
    }
}
