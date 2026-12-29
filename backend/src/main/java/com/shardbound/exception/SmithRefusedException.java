package com.shardbound.exception;

/** A weapon the smith did not temper, with the reason (P-73). Nothing was spent. HTTP 409. */
public class SmithRefusedException extends GameException {

    private final SmithRefusal reason;

    public SmithRefusedException(SmithRefusal reason, String message) {
        super(message);
        this.reason = reason;
    }

    public SmithRefusal reason() {
        return reason;
    }

    @Override
    public String code() {
        return "SMITH_REFUSED";
    }
}
