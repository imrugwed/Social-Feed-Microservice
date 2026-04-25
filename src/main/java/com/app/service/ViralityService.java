package com.app.service;

import com.app.enums.InteractionType;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ViralityService {

    private final StringRedisTemplate redisTemplate;

    public Long updateViralityScore(Long postId, InteractionType type) {
        String key = "post:" + postId + ":virality_score";

        return redisTemplate.opsForValue().increment(key, type.getScore());
    }

    public Long getScore(Long postId) {
        String key = "post:" + postId + ":virality_score";
        String value = redisTemplate.opsForValue().get(key);

        return value == null ? 0L : Long.parseLong(value);
    }
}