package com.example.ambiguity.acceptance;

import com.example.ambiguity.acceptance.dto.AcceptanceDtos.RunRequest;
import com.example.ambiguity.acceptance.dto.AcceptanceDtos.RunResponse;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/acceptance")
public class AcceptanceController {
  private final AcceptanceService service;

  public AcceptanceController(AcceptanceService service) {
    this.service = service;
  }

  @PostMapping("/runs")
  public RunResponse run(@RequestBody RunRequest request) {
    return service.run(request);
  }
}
