package com.store.be_api.cancellation;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/orders")
@RequiredArgsConstructor
public class CancellationController {
    private final CancellationService service;
    public record Decision(String reason) {}

    @GetMapping("/{orderId}/cancellations")
    public List<CancellationView> mine(Authentication auth, @PathVariable UUID orderId) {
        return service.mine(auth, orderId);
    }

    @PostMapping("/{orderId}/cancellations")
    public CancellationView submit(Authentication auth, @PathVariable UUID orderId,
                                   @RequestBody CancellationService.Submission input) {
        return service.submit(auth, orderId, input);
    }

    @GetMapping("/admin/cancellations")
    public CancellationService.Queue list(Authentication auth,
            @RequestParam(defaultValue = "REQUESTED") Cancellation.Status status,
            @RequestParam(defaultValue = "1") int page) {
        return service.list(auth, status, page);
    }

    @GetMapping("/admin/cancellations/{id}")
    public ResponseEntity<CancellationView> detail(Authentication auth, @PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.detail(auth,id));
    }

    @PostMapping("/admin/cancellations/{id}/approve")
    public CancellationView approve(Authentication auth, @PathVariable UUID id) {
        return service.review(auth,id,true,null);
    }

    @PostMapping("/admin/cancellations/{id}/reject")
    public CancellationView reject(Authentication auth, @PathVariable UUID id, @RequestBody Decision input) {
        return service.review(auth,id,false,input.reason());
    }

    @PostMapping("/admin/cancellations/{id}/refund")
    public CancellationView refund(Authentication auth, @PathVariable UUID id, @RequestParam String reference,
                                   @RequestParam(required = false) MultipartFile receipt) {
        return service.refund(auth,id,reference,receipt);
    }

    @GetMapping("/admin/cancellations/{id}/receipt")
    public ResponseEntity<byte[]> receipt(Authentication auth, @PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_PNG)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=receipt-" + id + ".png")
                .body(service.receipt(auth,id));
    }
}
