package com.vps.gestaopedidos.exception;

public class InvalidOrderStatusTransitionException extends BusinessException {

    public InvalidOrderStatusTransitionException(String message) {
        super(message);
    }
}
