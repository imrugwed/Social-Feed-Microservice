package com.app.guardrail;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class GuardrailService {

    private final StringRedisTemplate redisTemplate;

    public void checkHorizontalCap(Long postId) {
        String key = "post:" + postId + ":bot_count";

        Long count = redisTemplate.opsForValue().increment(key);

        if (count > 100) {
            redisTemplate.opsForValue().decrement(key);
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Bot comment limit reached");
        }
    }

    public void checkVerticalCap(int depthLevel) {
        if (depthLevel > 20) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Max depth exceeded"
            );
        }
    }

}