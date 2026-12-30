package com.kraft.web.api;

import com.kraft.config.auth.AccountPrincipal;
import com.kraft.service.PostService;
import com.kraft.web.api.dto.PostResponseDto;
import com.kraft.web.api.dto.PostSaveRequestDto;
import com.kraft.web.api.dto.PostUpdateRequestDto;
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

import java.util.Map;

@RequiredArgsConstructor
@RestController
@RequestMapping("/api/v1/posts")
public class PostApiController {

    private final PostService postService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Long> create(@AuthenticationPrincipal AccountPrincipal principal,
                             @Valid @RequestBody PostSaveRequestDto request) {
        return Map.of("id", postService.create(principal.getId(), request.title(), request.content()));
    }

    @PutMapping("/{id}")
    PostResponseDto update(@PathVariable Long id, @Valid @RequestBody PostUpdateRequestDto request) {
        return postService.update(id, request.title(), request.content(), request.version());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable Long id, @RequestParam long version) {
        postService.delete(id, version);
    }
}
