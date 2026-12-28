package edu.campus.repair.controller;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.service.DispatchWorkerService;
import edu.campus.repair.service.WorkerTaskCompletionService;
import edu.campus.repair.service.WorkerTaskCompletionService.Command;
import lombok.RequiredArgsConstructor;
import java.io.IOException;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 正式应用的实际维修完成入口，演练应用不挂载。 */
@RestController
@Profile("!emergency-simulation")
@RequiredArgsConstructor
public class WorkerTaskCompletionController {
    private final WorkerTaskCompletionService service;

    /** 上传本轮待完成现场证据，务必匹配真实工作版本。 */
    @PostMapping("/api/worker/tasks/{id}/repair/uploads")
    public ApiResponse<?> upload(@AuthenticationPrincipal CurrentUser user,@PathVariable String id,
            @RequestParam int version,@RequestParam MultipartFile file) throws IOException {
        return ApiResponse.ok(service.upload(user,DispatchWorkerService.id(id),version,file));
    }

    /** 完成认证维修工本人被派任务，不接受客户端指定负责人。 */
    @PostMapping("/api/worker/tasks/{id}/complete")
    public ApiResponse<?> complete(@AuthenticationPrincipal CurrentUser user,@PathVariable String id,
            @RequestBody Command command) {
        return ApiResponse.ok(service.complete(user,DispatchWorkerService.id(id),command));
    }
}
