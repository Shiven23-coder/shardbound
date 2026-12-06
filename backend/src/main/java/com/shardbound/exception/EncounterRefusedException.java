package com.shardbound.exception;

import com.shardbound.world.WorldPosition;
import org.jspecify.annotations.Nullable;

/**
 * An encounter the server refused, with the reason and, for a wary creep, how
 * long until it attacks again (P-71). Like any rejected world event it carries
 * the last validated position. HTTP 409.
 */
public class EncounterRefusedException extends WorldEventRejectedException {

    private final EncounterRefusal reason;
    private final @Nullable Long retryAfterMs;

    public EncounterRefusedException(EncounterRefusal reason, @Nullable Long retryAfterMs, String message,
                                     WorldPosition lastPosition) {
        super(message, lastPosition);
        this.reason = reason;
        this.retryAfterMs = retryAfterMs;
    }

    public EncounterRefusal reason() {
        return reason;
    }

    public @Nullable Long retryAfterMs() {
        return retryAfterMs;
    }

    @Override
    public String code() {
        return "ENCOUNTER_REFUSED";
    }
}
