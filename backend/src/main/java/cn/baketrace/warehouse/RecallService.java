package cn.baketrace.warehouse;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RecallService {
    private final InventoryMapper inventory;
    private final RecallMapper mapper;
    private final TraceService trace;

    public RecallService(InventoryMapper inventory, RecallMapper mapper, TraceService trace) {
        this.inventory = inventory;
        this.mapper = mapper;
        this.trace = trace;
    }

    record Confirmation(Long investigationId, List<Long> rootIds, String reason) {}
    record Result(boolean created, String recallNo) {}
    record Detail(@JsonUnwrapped RecallMapper.Head head, List<RecallMapper.FrozenLot> roots,
                  List<RecallMapper.FrozenLot> lots, List<TaskDetail> tasks) {}
    record TaskDetail(@JsonUnwrapped RecallMapper.Task task, List<RecallMapper.TaskLine> lines) {}
    record Feedback(Long lotId, BigDecimal received, BigDecimal remaining, BigDecimal sold, String note) {}
    record TaskReceipt(List<Feedback> lines) {}

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public Result confirm(Confirmation request, String username) {
        if (request.investigationId() == null || request.investigationId() <= 0) {
            throw ApiProblem.invalid("INVALID_INVESTIGATION", "请选择调查单");
        }
        if (request.rootIds() == null || request.rootIds().isEmpty()
                || request.rootIds().stream().anyMatch(id -> id == null || id <= 0)) {
            throw ApiProblem.invalid("INVALID_ROOTS", "请选择至少一个已核实的共同原料批次");
        }
        Set<Long> roots = new LinkedHashSet<>(request.rootIds());
        String reason = ReceiptRequest.requiredText(request.reason(), 512, "确认理由");

        if (inventory.lockInventory() == null) {
            throw new IllegalStateException("库存过账锁缺失");
        }
        var previous = mapper.forInvestigation(request.investigationId());
        if (previous != null) {
            if (reason.equals(previous.reason()) && roots.equals(Set.copyOf(mapper.rootIds(previous.id())))) {
                return new Result(false, previous.recallNo());
            }
            throw ApiProblem.conflict("RECALL_ALREADY_CONFIRMED", "本次调查已经确认召回 " + previous.recallNo());
        }

        Set<Long> affected = trace.recheck(request.investigationId(), List.copyOf(roots));
        if (!affected.containsAll(roots)) {
            throw new IllegalStateException("受影响范围缺少选定原料");
        }
        long id = mapper.nextId();
        String number = "ZH-" + id;
        mapper.insertHead(id, number, request.investigationId(), reason, username);
        mapper.insertRoots(id, roots);
        if (mapper.snapshot(id, affected) != affected.size()) {
            throw new IllegalStateException("影响范围内的批次不完整");
        }
        mapper.holdLots(id);
        mapper.createTasks(id);
        mapper.createTaskLines(id);
        return new Result(true, number);
    }

    public List<RecallMapper.Head> all() {
        return mapper.all();
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Detail detail(String number) {
        var head = mapper.byNumber(number);
        if (head == null) {
            throw ApiProblem.notFound("RECALL_NOT_FOUND", "找不到召回单 " + number);
        }
        List<TaskDetail> tasks = mapper.recallTasks(head.id()).stream().map(this::withLines).toList();
        return new Detail(head, mapper.roots(head.id()), mapper.lots(head.id()), tasks);
    }

    public List<RecallMapper.Task> ownTasks(long storeId) {
        return mapper.storeTasks(storeId);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public TaskDetail ownTask(long taskId, long storeId) {
        var task = mapper.task(taskId);
        checkOwner(task == null ? null : task.storeId(), storeId);
        return withLines(task);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public TaskDetail submit(long taskId, long storeId, String username, TaskReceipt receipt) {
        checkOwner(mapper.lockTask(taskId), storeId);
        var task = mapper.task(taskId);
        var expected = mapper.taskLines(taskId);
        if (receipt.lines() == null || receipt.lines().size() != expected.size()) {
            throw ApiProblem.invalid("INVALID_TASK_LINES", "请逐批填写本任务的所有明细");
        }

        var byLot = new HashMap<Long, Feedback>();
        for (var line : receipt.lines()) {
            if (line == null || line.lotId() == null || byLot.containsKey(line.lotId())) {
                throw ApiProblem.invalid("INVALID_TASK_LINES", "回执含有空白或重复的批次");
            }
            requireNonnegativePieces(line.received());
            requireNonnegativePieces(line.remaining());
            requireNonnegativePieces(line.sold());
            String note = line.note() == null ? "" : line.note().strip();
            if (note.length() > 512) {
                throw ApiProblem.invalid("INVALID_NOTE", "差异说明不能超过 512 个字符");
            }
            byLot.put(line.lotId(), new Feedback(line.lotId(), line.received(), line.remaining(), line.sold(),
                    note.isEmpty() ? null : note));
        }

        boolean completed = "COMPLETED".equals(task.status());
        for (var row : expected) {
            var input = byLot.get(row.lotId());
            if (input == null) {
                throw ApiProblem.invalid("INVALID_TASK_LINES", "回执中存在本任务以外的批次");
            }
            boolean differs = input.received().compareTo(row.expected()) != 0
                    || input.remaining().add(input.sold()).compareTo(input.received()) != 0;
            if (differs && input.note() == null) {
                throw ApiProblem.invalid("DIFFERENCE_NOTE_REQUIRED", "请说明批号 " + row.lotNo() + " 的数量差异");
            }
            if (completed && (input.received().compareTo(row.received()) != 0
                    || input.remaining().compareTo(row.remaining()) != 0 || input.sold().compareTo(row.sold()) != 0
                    || !Objects.equals(input.note(), row.note()))) {
                throw ApiProblem.conflict("TASK_ALREADY_COMPLETED", "任务已提交回执，不能覆盖原记录");
            }
        }
        if (!completed) {
            for (var line : byLot.values()) {
                mapper.saveLine(taskId, line);
            }
            mapper.finish(taskId, username);
        }
        return withLines(mapper.task(taskId));
    }

    private TaskDetail withLines(RecallMapper.Task task) {
        return new TaskDetail(task, mapper.taskLines(task.id()));
    }

    private static void checkOwner(Long owner, long storeId) {
        if (owner == null) {
            throw ApiProblem.notFound("TASK_NOT_FOUND", "找不到核查任务");
        }
        if (owner != storeId) {
            throw ApiProblem.forbidden("TASK_FORBIDDEN", "只能处理本店的核查任务");
        }
    }

    private static void requireNonnegativePieces(BigDecimal value) {
        if (value == null || value.signum() < 0 || value.stripTrailingZeros().scale() > 0
                || value.compareTo(BigDecimal.TEN.pow(18)) >= 0) {
            throw ApiProblem.invalid("INVALID_QUANTITY", "实收、尚存和已售须为最多 18 位的非负整数");
        }
    }
}
