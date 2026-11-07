package com.retailos.backend;
import org.springframework.web.bind.annotation.*;
@RestController
public class BackroomController {
    private final BackroomService service;
    public BackroomController(BackroomService service) { this.service=service; }
    @GetMapping("/api/backroom/summary") public BackroomService.Summary summary() { return service.summary(); }
    @GetMapping("/api/backroom/priorities") public java.util.List<BackroomService.Pull> priorities() { return service.priorities(); }
    @PostMapping("/api/backroom/priorities/{id}/pull") public BackroomService.Transfer pull(@PathVariable long id) { return service.start(id); }
    public record Confirmation(@jakarta.validation.constraints.Positive Integer quantity) {}
    @GetMapping("/api/backroom/pulls") public java.util.List<BackroomService.Transfer> active() { return service.active(); }
    @PostMapping("/api/backroom/pulls/{id}/complete") public BackroomService.Transfer complete(@PathVariable long id,@jakarta.validation.Valid @RequestBody Confirmation request) { return service.finish(id,request.quantity(),false); }
    @PostMapping("/api/backroom/pulls/{id}/cancel") public BackroomService.Transfer cancel(@PathVariable long id) { return service.finish(id,null,true); }
}
