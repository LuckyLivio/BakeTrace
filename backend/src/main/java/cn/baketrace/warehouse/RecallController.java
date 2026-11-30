package cn.baketrace.warehouse;

import java.util.List;

import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class RecallController {
    private final RecallService service;

    public RecallController(RecallService service) {
        this.service = service;
    }

    record Acknowledgement(String recallNo) {}

    @PostMapping("/recalls")
    public ResponseEntity<Acknowledgement> confirm(@RequestBody RecallService.Confirmation request, HttpSession session) {
        var user = SessionUser.require(session);
        if (!"QUALITY".equals(user.role())) {
            throw ApiProblem.forbidden("ROLE_FORBIDDEN", "需要品控员确认召回");
        }
        var result = service.confirm(request, user.username());
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(new Acknowledgement(result.recallNo()));
    }

    @GetMapping("/recalls")
    public List<RecallMapper.Head> all(HttpSession session) {
        requireRecallReader(session);
        return service.all();
    }

    @GetMapping("/recalls/{number}")
    public RecallService.Detail detail(@PathVariable String number, HttpSession session) {
        requireRecallReader(session);
        return service.detail(number);
    }

    @GetMapping("/tasks")
    public List<RecallMapper.Task> tasks(HttpSession session) {
        return service.ownTasks(storeUser(session).storeId());
    }

    @GetMapping("/tasks/{id}")
    public RecallService.TaskDetail task(@PathVariable long id, HttpSession session) {
        return service.ownTask(id, storeUser(session).storeId());
    }

    @PostMapping("/tasks/{id}/receipt")
    public RecallService.TaskDetail submit(@PathVariable long id, @RequestBody RecallService.TaskReceipt receipt,
                                          HttpSession session) {
        var user = storeUser(session);
        return service.submit(id, user.storeId(), user.username(), receipt);
    }

    private static void requireRecallReader(HttpSession session) {
        var user = SessionUser.require(session);
        if (!"QUALITY".equals(user.role()) && !"WAREHOUSE".equals(user.role())) {
            throw ApiProblem.forbidden("ROLE_FORBIDDEN", "本账号无权查看召回单");
        }
    }

    private static SessionUser storeUser(HttpSession session) {
        var user = SessionUser.require(session);
        if (!"STORE".equals(user.role()) || user.storeId() == null) {
            throw ApiProblem.forbidden("ROLE_FORBIDDEN", "请使用门店账号查看本店任务");
        }
        return user;
    }
}
