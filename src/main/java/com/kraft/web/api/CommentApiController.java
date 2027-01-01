package com.kraft.web.api;

import com.kraft.config.auth.AccountPrincipal;
import com.kraft.domain.comment.CommentView;
import com.kraft.service.CommentService;
import com.kraft.web.KstFormatter;
import com.kraft.web.api.dto.CommentResponseDto;
import com.kraft.web.api.dto.CommentSaveRequestDto;
import com.kraft.web.api.dto.CommentUpdateRequestDto;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RequiredArgsConstructor
@RestController
@RequestMapping("/api/v1/posts/{postId}/comments")
public class CommentApiController {

    private final CommentService commentService;
    private final KstFormatter kst;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    CommentResponseDto add(@PathVariable Long postId, @AuthenticationPrincipal AccountPrincipal principal,
                           @Valid @RequestBody CommentSaveRequestDto request) {
        CommentView view = commentService.add(postId, principal.getId(), request.content(),
                request.parentId());
        return response(view, commentService.pageOf(postId, view));
    }

    @PutMapping("/{commentId}")
    CommentResponseDto update(@PathVariable Long postId, @PathVariable Long commentId,
                              @AuthenticationPrincipal AccountPrincipal principal,
                              @Valid @RequestBody CommentUpdateRequestDto request) {
        return response(commentService.update(postId, commentId, principal, request.content(), request.version()),
                null);
    }

    @DeleteMapping("/{commentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable Long postId, @PathVariable Long commentId,
                @AuthenticationPrincipal AccountPrincipal principal, @RequestParam long version) {
        commentService.delete(postId, commentId, principal, version);
    }

    private CommentResponseDto response(CommentView view, Integer page) {
        return new CommentResponseDto(view.id(), view.authorName(), view.content(), kst.format(view.createdAt()),
                view.version(), page);
    }
}
