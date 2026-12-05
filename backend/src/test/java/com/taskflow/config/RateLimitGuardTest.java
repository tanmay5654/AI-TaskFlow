package com.taskflow.config;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import java.time.Duration;
import static org.junit.jupiter.api.Assertions.*;
class RateLimitGuardTest {
 @Test void rejectsRequestsAfterConfiguredWindowLimit(){var guard=new RateLimitGuard();guard.check("user-1",1,Duration.ofMinutes(1));assertThrows(ResponseStatusException.class,()->guard.check("user-1",1,Duration.ofMinutes(1)));}
 @Test void tracksDifferentUsersSeparately(){var guard=new RateLimitGuard();guard.check("user-1",1,Duration.ofMinutes(1));assertDoesNotThrow(()->guard.check("user-2",1,Duration.ofMinutes(1)));}
}
