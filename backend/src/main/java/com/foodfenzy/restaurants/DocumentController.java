package com.foodfenzy.restaurants;

import java.io.IOException;
import java.security.Principal;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1")
public class DocumentController {
  private final DocumentService docs;

  public DocumentController(DocumentService d) {
    docs = d;
  }

  @GetMapping({"/owner/restaurants/{id}/documents", "/admin/restaurants/{id}/documents"})
  public Object list(Principal p, @PathVariable long id) {
    return docs.list(p.getName(), id);
  }

  @PostMapping(value = "/owner/restaurants/{id}/documents", consumes = "multipart/form-data")
  public Object upload(
      Principal p,
      @PathVariable long id,
      @RequestParam String fssaiNumber,
      @RequestPart MultipartFile file)
      throws IOException {
    return docs.upload(p.getName(), id, fssaiNumber, file);
  }

  @GetMapping("/documents/{id}")
  public ResponseEntity<byte[]> read(
      Principal p, @PathVariable UUID id, @RequestParam(defaultValue = "false") boolean preview)
      throws IOException {
    return docs.read(p.getName(), id, preview);
  }
}
