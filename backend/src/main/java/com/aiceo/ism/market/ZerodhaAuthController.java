package com.aiceo.ism.market;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth/zerodha")
public class ZerodhaAuthController {
    private final ZerodhaAuthService zerodhaAuthService;

    public ZerodhaAuthController(ZerodhaAuthService zerodhaAuthService) {
        this.zerodhaAuthService = zerodhaAuthService;
    }

    @GetMapping("/login")
    ZerodhaLoginResponse login() {
        return zerodhaAuthService.login();
    }

    @GetMapping("/callback")
    ZerodhaCallbackResponse callback(
            @RequestParam(name = "request_token", required = false) String requestToken,
            @RequestParam(name = "status", required = false) String status
    ) {
        return zerodhaAuthService.callback(requestToken, status);
    }
}
