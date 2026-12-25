package business_errors;

public class BusinessException extends RuntimeException {
    public enum BusinessCode {
        INVALID_INPUT,
        SETUP_COMPLETE,
        INVALID_LOGIN,
        SESSION_REQUIRED,
        ACCESS_DENIED,
        DUPLICATE_ACCOUNT,
        NOT_FOUND,
        LAST_OWNER,
        SHIFT_OPEN,
        NO_SHIFT,
        SHIFT_CLOSED,
        HASH_FAILURE,
        SAVE_FAILED,
        INTEGRATION_FAILURE
    }

    private final BusinessCode code;
    public BusinessCode getBusinessCode() {
        return code;
    }

    public BusinessException(BusinessCode code) {
        super(messageFor(code));
        this.code = code;
    }

    private static String messageFor(BusinessCode code) {
        switch (code) {
            case INVALID_INPUT:
                return "Check the supplied values.";
            case SETUP_COMPLETE:
                return "Setup already completed. Sign in.";
            case INVALID_LOGIN:
                return "Invalid username or password.";
            case SESSION_REQUIRED:
                return "Please sign in again.";
            case ACCESS_DENIED:
                return "You do not have permission.";
            case DUPLICATE_ACCOUNT:
                return "Employee ID or username already exists.";
            case NOT_FOUND:
                return "Record not found.";
            case LAST_OWNER:
                return "Keep at least one active owner.";
            case SHIFT_OPEN:
                return "Close the current shift first.";
            case NO_SHIFT:
                return "No active shift.";
            case SHIFT_CLOSED:
                return "Shift already closed.";
            case HASH_FAILURE:
                return "Credential service unavailable.";
            case SAVE_FAILED:
                return "Save failed. Previous data retained.";
            case INTEGRATION_FAILURE:
                return "Action failed. Check module configuration.";
            default:
                return "Action failed.";
        }
    }

    public static String validateId(String s) {
        if (s == null) {
            throw new BusinessException(BusinessCode.INVALID_INPUT);
        }
        try {
            int value = Integer.parseInt(s);
            if (value <= 0 || !Integer.toString(value).equals(s)) {
                throw new BusinessException(BusinessCode.INVALID_INPUT);
            }
            return s;
        } catch (IllegalArgumentException e) {
            throw new BusinessException(BusinessCode.INVALID_INPUT);
        }
    }

    public static String validateText(String s) {
        if (s == null || s.isBlank()) {
            throw new BusinessException(BusinessCode.INVALID_INPUT);
        }
        for (int i = 0; i < s.length(); i++) {
            if (Character.isISOControl(s.charAt(i))) {
                throw new BusinessException(BusinessCode.INVALID_INPUT);
            }
        }
        return s.strip();
    }

    public static java.math.BigDecimal validateAmount(java.math.BigDecimal a) {
        if (a == null || a.signum() < 0) {
            throw new BusinessException(BusinessCode.INVALID_INPUT);
        }
        return a;
    }
}
