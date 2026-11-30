package cn.baketrace.warehouse;

import org.springframework.http.HttpStatus;

class ApiProblem extends RuntimeException {
    final HttpStatus status;
    final String code;

    final String lotNo;
    final String recallNo;

    private ApiProblem(HttpStatus status, String code, String message) {
        this(status, code, message, null, null);
    }

    private ApiProblem(HttpStatus status, String code, String message, String lotNo, String recallNo) {
        super(message);
        this.status = status;
        this.code = code;
        this.lotNo = lotNo;
        this.recallNo = recallNo;
    }

    static ApiProblem unauthorized() {
        return new ApiProblem(HttpStatus.UNAUTHORIZED, "LOGIN_REQUIRED", "请先登录");
    }

    static ApiProblem forbidden(String code, String message) {
        return new ApiProblem(HttpStatus.FORBIDDEN, code, message);
    }

    static ApiProblem frozen(String lotNo, String recallNo) {
        String message = "批号 " + lotNo + " 已冻结" + (recallNo == null ? "" : "，召回单 " + recallNo);
        return new ApiProblem(HttpStatus.CONFLICT, "LOT_FROZEN", message, lotNo, recallNo);
    }

    static ApiProblem invalid(String code, String message) {
        return new ApiProblem(HttpStatus.BAD_REQUEST, code, message);
    }

    static ApiProblem conflict(String code, String message) {
        return new ApiProblem(HttpStatus.CONFLICT, code, message);
    }

    static ApiProblem notFound(String code, String message) {
        return new ApiProblem(HttpStatus.NOT_FOUND, code, message);
    }
}
