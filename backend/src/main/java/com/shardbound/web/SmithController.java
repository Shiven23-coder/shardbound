package com.shardbound.web;

import com.shardbound.config.OpenApiConfig;
import com.shardbound.engine.GameEngine;
import com.shardbound.engine.GameState;
import com.shardbound.view.SessionView;
import com.shardbound.web.Requests.ItemRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The smith panel (P-73): temper a weapon one step, or leave. Both are keyed (P-56). Thin: the engine does the work. */
@RestController
@RequestMapping("/api/smith")
@Tag(name = "smith")
public class SmithController {

    private final GameEngine engine;

    public SmithController(GameEngine engine) {
        this.engine = engine;
    }

    @PostMapping("/temper")
    @Operation(operationId = "smithTemper", summary = "Raise a carried weapon one upgrade level for Shards and a material (P-73)")
    @SecurityRequirement(name = OpenApiConfig.SESSION_SCHEME)
    public SessionView temper(@CurrentGame GameState state, @Valid @RequestBody ItemRequest body,
                              @Parameter(name = IdempotencyKeys.HEADER, in = ParameterIn.HEADER, required = true, description = "A new UUID per action (P-56)") @RequestHeader(name = IdempotencyKeys.HEADER, required = false) @Nullable String key) {
        return engine.once(state, IdempotencyKeys.of("smith/temper", key, body),
                () -> engine.temper(state, body.itemId()));
    }

    @PostMapping("/leave")
    @Operation(operationId = "smithLeave", summary = "Close the smith panel and walk on")
    @SecurityRequirement(name = OpenApiConfig.SESSION_SCHEME)
    public SessionView leave(@CurrentGame GameState state,
                             @Parameter(name = IdempotencyKeys.HEADER, in = ParameterIn.HEADER, required = true, description = "A new UUID per action (P-56)") @RequestHeader(name = IdempotencyKeys.HEADER, required = false) @Nullable String key) {
        return engine.once(state, IdempotencyKeys.of("smith/leave", key, null), () -> engine.leaveSmith(state));
    }
}
