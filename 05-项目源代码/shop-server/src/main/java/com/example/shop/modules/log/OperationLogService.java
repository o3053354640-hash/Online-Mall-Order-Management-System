package com.example.shop.modules.log;

import com.example.shop.modules.log.entity.OperationLog;
import com.example.shop.modules.log.mapper.OperationLogMapper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Service
public class OperationLogService {

    private final OperationLogMapper operationLogMapper;

    public OperationLogService(OperationLogMapper operationLogMapper) {
        this.operationLogMapper = operationLogMapper;
    }

    /**
     * 敏感操作留痕：登录、取消、发货、审核、导出等。
     */
    @Async
    public void log(Long userId, String username, String action, String targetType,
                    String targetId, String detail, String ip) {
        try {
            operationLogMapper.insert(new OperationLog(userId, username, action, targetType, targetId, detail, ip));
        } catch (Exception ignored) {
            // 日志不阻断主流程
        }
    }
}
