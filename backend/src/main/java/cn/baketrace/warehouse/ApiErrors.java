package cn.baketrace.warehouse;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonMappingException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class ApiErrors {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record ErrorView(String code, String message, String lotNo, String recallNo) {}

    @ExceptionHandler(ApiProblem.class)
    ResponseEntity<ErrorView> businessError(ApiProblem problem) {
        return ResponseEntity.status(problem.status).body(new ErrorView(problem.code, problem.getMessage(),
                problem.lotNo, problem.recallNo));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErrorView> malformedBody(HttpMessageNotReadableException ex) {
        if (ex.getCause() instanceof JsonMappingException mapping
                && mapping.getPath().stream().anyMatch(field -> "quantity".equals(field.getFieldName())
                        || "outputQuantity".equals(field.getFieldName()))) {
            return businessError(ApiProblem.invalid("INVALID_QUANTITY", "数量须填写有效数字"));
        }
        return businessError(ApiProblem.invalid("INVALID_REQUEST", "请检查单据字段和 JSON 格式"));
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    ResponseEntity<ErrorView> missingParameter(MissingServletRequestParameterException ex) {
        return businessError(ApiProblem.invalid("INVALID_FIELD", "缺少查询参数 " + ex.getParameterName()));
    }
}
