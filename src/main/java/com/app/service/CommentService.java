package com.app.service;

import com.app.entity.Comment;
import com.app.entity.Post;
import com.app.enums.InteractionType;
import com.app.guardrail.GuardrailService;
import com.app.repository.CommentRepository;
import com.app.repository.PostRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CommentService {

    private final CommentRepository commentRepository;
    private final GuardrailService guardrailService;
    private final ViralityService viralityService;
    private final PostRepository postRepository;
    private final NotificationService notificationService;

    @Transactional
    public Comment addComment(Comment comment) {

        Post post = postRepository.findById(comment.getPostId())
                .orElseThrow(() -> new RuntimeException("Post not found"));

        Long humanId = post.getAuthorId();

        if ("BOT".equals(comment.getAuthorType())) {

            guardrailService.checkHorizontalCap(comment.getPostId());

            guardrailService.checkVerticalCap(comment.getDepthLevel());

            // guardrailService.checkCooldown(comment.getAuthorId(), humanId);
        }

        Comment savedComment = commentRepository.save(comment);


        if ("BOT".equals(comment.getAuthorType())) {

            notificationService.handleBotInteraction(
                    humanId,
                    "Bot " + comment.getAuthorId() + " replied to your post"
            );

            viralityService.updateViralityScore(
                    comment.getPostId(),
                    InteractionType.BOT_REPLY
            );
        }

        else if ("USER".equals(comment.getAuthorType())) {

            viralityService.updateViralityScore(
                    comment.getPostId(),
                    InteractionType.HUMAN_COMMENT
            );
        }

        return savedComment;
    }
}
