package ru.helpdesk.error;

/** Коды ошибок API с соответствующими HTTP-статусами. */
public enum ErrorCode {
    VALIDATION_ERROR(400),
    UNKNOWN_CATEGORY(400),
    INVALID_DUE_DATE(400),
    INVALID_PERIOD(400),
    EMPTY_UPDATE(400),
    TICKET_NOT_FOUND(404),
    INVALID_STATUS_TRANSITION(409),
    TICKET_CLOSED(409),
    CONCURRENT_MODIFICATION(409),
    DUPLICATE_CATEGORY(409),
    INTERNAL_ERROR(500);

    private final int httpStatus;

    ErrorCode(int httpStatus) {
        this.httpStatus = httpStatus;
    }

    public int httpStatus() {
        return httpStatus;
    }
}
