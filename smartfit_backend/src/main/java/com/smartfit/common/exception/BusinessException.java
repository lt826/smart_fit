package com.smartfit.common.exception;

import lombok.Getter;

/**
 * 业务异常:service层主动抛出,由全局异常处理器统一转成Result
 */
@Getter
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;

    public BusinessException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
    }

    /** 使用错误码的默认message,但替换成自定义提示 */
    public BusinessException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }
}
