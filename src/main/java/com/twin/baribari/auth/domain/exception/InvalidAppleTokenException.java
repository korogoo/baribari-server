package com.twin.baribari.auth.domain.exception;

public class InvalidAppleTokenException extends RuntimeException {

    public InvalidAppleTokenException() {
        super("유효하지 않은 Apple identity token 입니다.");
    }
}
