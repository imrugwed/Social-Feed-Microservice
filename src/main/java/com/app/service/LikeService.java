package com.app.service;

import com.app.enums.InteractionType;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class LikeService {

    private final StringRedisTemplate redisTemplate;
    private final ViralityService viralityService;

    public Long likePost(Long postId) {
        String key = "post:likes:" + postId;

        Long likes = redisTemplate.opsForValue().increment(key);

        viralityService.updateViralityScore(
                postId,
                InteractionType.HUMAN_LIKE
        );

        return likes;
    }

}