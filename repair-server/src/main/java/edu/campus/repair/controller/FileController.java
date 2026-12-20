package edu.campus.repair.controller;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.service.FileStorageService;
import java.io.IOException;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** 报修附件访问入口。 */
@RestController
@RequiredArgsConstructor
public class FileController {
    private final FileStorageService storage;

    /** 上传临时文件。 */
    @PostMapping("/api/files")
    public ResponseEntity<ApiResponse<Map<String, String>>> upload(@RequestParam MultipartFile file,
            @AuthenticationPrincipal CurrentUser user) throws IOException {
        ReportController.requireReporter(user);
        return ResponseEntity.status(201).body(ApiResponse.ok(storage.upload(user.id(), file)));
    }

    /** 按权限预览。 */
    @GetMapping("/api/files/{id}")
    public ResponseEntity<byte[]> read(@PathVariable long id, @AuthenticationPrincipal CurrentUser user) throws IOException {
        var content = storage.read(id, user);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(content.mime())).eTag(content.tag())
                .header("Cache-Control", "private, no-store").body(content.bytes());
    }

    /** 可重复删除本人临时文件。 */
    @DeleteMapping("/api/files/{id}")
    public ResponseEntity<Void> delete(@PathVariable long id, @AuthenticationPrincipal CurrentUser user) {
        storage.delete(id, user.id());
        return ResponseEntity.noContent().build();
    }
}
