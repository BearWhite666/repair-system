package edu.campus.repair.util;

import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Strict UTF-8 CSV reader with logical records and original physical line numbers. */
public final class UserCsv {
    /** Upper bound for one entire upload in bytes. */
    public static final int MAX_BYTES = 2 * 1024 * 1024;
    /** Versioned public template. */
    public static final String HEADER =
            "username,displayName,personType,startYear,orgCode,phone,building,role,sourcePersonKey";

    private UserCsv() { }

    /** One record, with its one-based starting line in the original file. */
    public record Record(int line, List<String> fields) { }

    /** Validate the whole CSV's encoding, header and grammar before returning its data records. */
    public static List<Record> parse(byte[] bytes) {
        return parse(bytes, List.of(HEADER.split(",")), Integer.MAX_VALUE);
    }

    /** 复用严格 CSV 解析器，调用方提供不同表头与记录上限。 */
    public static List<Record> parse(byte[] bytes, List<String> expectedHeader, int maxRecords) {
        if (bytes.length == 0 || bytes.length > MAX_BYTES) {
            throw invalid(bytes.length == 0 ? "EMPTY_FILE" : "FILE_TOO_LARGE");
        }
        String content;
        try {
            content = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            throw invalid("INVALID_ENCODING");
        }
        if (content.startsWith("\uFEFF")) {
            content = content.substring(1);
        }
        content = content.replace("\r\n", "\n").replace('\r', '\n');
        List<Record> records = new ArrayList<>();
        List<String> fields = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        boolean closed = false;
        int line = 1;
        int start = 1;
        for (int i = 0; i <= content.length(); i++) {
            if (i == content.length() && quoted) {
                throw invalid("INVALID_CSV");
            }
            char ch = i == content.length() ? '\n' : content.charAt(i);
            if (quoted) {
                if (ch == '"' && i + 1 < content.length() && content.charAt(i + 1) == '"') {
                    field.append('"');
                    i++;
                } else if (ch == '"') {
                    quoted = false;
                    closed = true;
                } else {
                    field.append(ch);
                    if (ch == '\n') {
                        line++;
                    }
                }
            } else if (ch == ',' || ch == '\n') {
                fields.add(field.toString());
                field.setLength(0);
                closed = false;
                if (ch == '\n') {
                    if (fields.size() != 1 || !fields.get(0).isBlank()) {
                        records.add(new Record(start, List.copyOf(fields)));
                    }
                    fields.clear();
                    line++;
                    start = line;
                }
            } else if (closed || (ch == '"' && field.length() != 0) || ch == '\0') {
                throw invalid("INVALID_CSV");
            } else if (ch == '"') {
                quoted = true;
            } else {
                field.append(ch);
            }
        }
        if (records.isEmpty() || records.get(0).line() != 1
                || !records.get(0).fields().equals(expectedHeader)) {
            throw invalid("INVALID_HEADER");
        }
        if (records.size() == 1) {
            throw invalid("EMPTY_FILE");
        }
        if (records.size() - 1 > maxRecords) {
            throw invalid("TOO_MANY_ROWS");
        }
        return records.subList(1, records.size());
    }

    /** Construct a safe file-level error without echoing uploaded data. */
    private static BizException invalid(String reason) {
        return new BizException(BizCode.VALIDATION, reason, "Check the CSV template, encoding and file size");
    }
}
