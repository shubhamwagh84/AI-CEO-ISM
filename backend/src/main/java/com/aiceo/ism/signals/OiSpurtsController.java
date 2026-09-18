package com.aiceo.ism.signals;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/oi-spurts")
public class OiSpurtsController {
    private final OiSpurtsService oiSpurtsService;

    public OiSpurtsController(OiSpurtsService oiSpurtsService) {
        this.oiSpurtsService = oiSpurtsService;
    }

    @GetMapping
    OiSpurtsResponse latest(@RequestParam(name = "refresh", defaultValue = "false") boolean refresh) {
        return oiSpurtsService.latest(refresh);
    }

    @GetMapping("/rank-history")
    OiSpurtRankHistoryResponse rankHistory(@RequestParam("symbol") String symbol) {
        return oiSpurtsService.rankHistory(symbol);
    }
}
