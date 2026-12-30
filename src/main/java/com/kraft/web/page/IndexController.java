package com.kraft.web.page;

import com.kraft.service.CommentService;
import com.kraft.service.PostService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

@RequiredArgsConstructor
@Controller
public class IndexController {

    private final PostService postService;
    private final CommentService commentService;

    @GetMapping("/")
    String home(@RequestParam(defaultValue = "1") int page, Model model) {
        model.addAttribute("posts", postService.list(Math.max(page, 1)));
        return "index";
    }

    @GetMapping("/posts/{id}")
    String detail(@PathVariable Long id, @RequestParam(defaultValue = "1") int commentPage, Model model) {
        model.addAttribute("post", postService.get(id));
        model.addAttribute("comments", commentService.list(id, Math.max(commentPage, 1)));
        model.addAttribute("commentCount", commentService.count(id));
        return "post";
    }
}
