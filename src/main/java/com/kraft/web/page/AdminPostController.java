package com.kraft.web.page;

import com.kraft.service.PostService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;

@RequiredArgsConstructor
@Controller
@RequestMapping("/admin/posts")
public class AdminPostController {

    private final PostService postService;

    @GetMapping("/new")
    String createForm(Model model) {
        model.addAttribute("post", null);
        return "admin/post-form";
    }

    @GetMapping("/{id}/edit")
    String editForm(@PathVariable Long id, Model model) {
        model.addAttribute("post", postService.get(id));
        return "admin/post-form";
    }
}
