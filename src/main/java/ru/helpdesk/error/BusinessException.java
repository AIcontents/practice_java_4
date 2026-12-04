package ru.helpdesk.error;

/** Нарушение бизнес-правила или некорректный запрос; преобразуется в ответ с кодом {@link ErrorCode}. */
public class BusinessException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final ErrorCode code;

    public BusinessException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public ErrorCode code() {
        return code;
    }
}
