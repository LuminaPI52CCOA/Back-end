package com.lumina.backend.exception;

import org.springframework.security.core.AuthenticationException;

public class SenhaProvisoriaExpiradaException extends AuthenticationException {
    public SenhaProvisoriaExpiradaException(String message) {
        super(message);
    }
}
