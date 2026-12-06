package com.shardbound.web;

import com.shardbound.exception.EncounterRefusal;
import com.shardbound.exception.EncounterRefusedException;
import com.shardbound.world.Facing;
import com.shardbound.world.WorldPosition;
import org.junit.jupiter.api.Test;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;

/** A refused encounter's problem carries its reason and, for a wary creep, when to ask again (P-71). */
class ApiExceptionHandlerTest {

    private final ApiExceptionHandler handler = new ApiExceptionHandler(mock(GameSessions.class));
    private final WorldPosition last = new WorldPosition("eldmere_cottage_lane", 120, 168, Facing.DOWN);

    private Map<String, Object> problem(EncounterRefusedException refusal) {
        ResponseEntity<ProblemDetail> response = handler.gameException(refusal, new MockHttpServletRequest());
        assertEquals(409, response.getStatusCode().value());
        return response.getBody().getProperties();
    }

    @Test
    void aWaryCreepsRefusalSaysWhyAndWhenToAskAgain() {
        Map<String, Object> body = problem(new EncounterRefusedException(EncounterRefusal.CREEP_WARY, 640L, "Not yet.", last));
        assertEquals("ENCOUNTER_REFUSED", body.get("code"));
        assertEquals("CREEP_WARY", body.get("reason"));
        assertEquals(640L, body.get("retryAfterMs"));
        assertEquals(Map.of("areaId", "eldmere_cottage_lane", "x", 120, "y", 168, "facing", "DOWN"), body.get("lastPosition"));
    }

    @Test
    void otherRefusalsSayWhyWithoutATime() {
        Map<String, Object> body = problem(new EncounterRefusedException(EncounterRefusal.CREEP_DEFEATED, null, "Down.", last));
        assertEquals("CREEP_DEFEATED", body.get("reason"));
        assertFalse(body.containsKey("retryAfterMs"));
    }
}
