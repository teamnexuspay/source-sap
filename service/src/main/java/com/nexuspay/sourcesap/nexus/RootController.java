package com.nexuspay.sourcesap.nexus;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.view.RedirectView;

@Controller
public class RootController {

    @GetMapping("/")
    public RedirectView swagger() {
        return new RedirectView("/swagger-ui/index.html");
    }
}
