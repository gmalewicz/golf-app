package com.greg.golf.error;

public class InvalidTeamsException extends RuntimeException {

    public InvalidTeamsException(String reason) {
        super(reason);
    }
}
