package com.taskflow.config;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import java.time.*;
import java.util.concurrent.ConcurrentHashMap;
@Component public class RateLimitGuard {
 private record Window(Instant start,int count){}
 private final ConcurrentHashMap<String,Window> windows=new ConcurrentHashMap<>();
 public void check(String key,int max,Duration duration){Instant now=Instant.now();Window updated=windows.compute(key,(k,old)->old==null||now.isAfter(old.start().plus(duration))?new Window(now,1):new Window(old.start(),old.count()+1));if(updated.count()>max)throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Too many requests; try again later");if(windows.size()>10000)windows.entrySet().removeIf(e->now.isAfter(e.getValue().start().plus(Duration.ofHours(1))));}
}
