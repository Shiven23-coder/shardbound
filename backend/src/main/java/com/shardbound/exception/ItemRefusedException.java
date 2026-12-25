package com.shardbound.exception;

/** An item that was not used because it would do nothing (P-74). It is still in the bag, and no turn passed. HTTP 409. */
public class ItemRefusedException extends GameException {

    private final ItemRefusal reason;

    public ItemRefusedException(ItemRefusal reason, String message) {
        super(message);
        this.reason = reason;
    }

    public ItemRefusal reason() {
        return reason;
    }

    @Override
    public String code() {
        return "ITEM_REFUSED";
    }
}
