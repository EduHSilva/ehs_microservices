package com.edu.silva.budgets.controllers;

import com.edu.silva.common.DefaultResponse;
import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@Hidden
@RestController
public class PingController {
    @GetMapping("/ping")
    public DefaultResponse<Void> index() {
        return new DefaultResponse<Void>("pong");
    }
}
