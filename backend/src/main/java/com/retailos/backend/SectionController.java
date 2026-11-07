package com.retailos.backend;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import org.springframework.web.server.ResponseStatusException;
@RestController
public class SectionController {
    private final SectionRepository sections;
    private final AuditService audit;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    public SectionController(SectionRepository sections, AuditService audit, org.springframework.jdbc.core.JdbcTemplate jdbc) { this.sections=sections; this.audit=audit; this.jdbc=jdbc; }
    public record NewSection(@NotBlank @Size(max=80) String name) {}
    @GetMapping("/api/sections") public java.util.List<SectionEntity> list() { return sections.findAllByOrderByNameAsc(); }
    @PostMapping("/api/sections") @org.springframework.transaction.annotation.Transactional
    @ResponseStatus(HttpStatus.CREATED) public SectionEntity create(@Valid @RequestBody NewSection request) {
        String name=request.name().strip();
        if(sections.findByNameIgnoreCase(name).isPresent()) throw new ResponseStatusException(HttpStatus.CONFLICT,"Section already exists");
        var section=sections.saveAndFlush(new SectionEntity(name));
        audit.record("SECTION_CREATED","SECTION",section.getId(),"Section created: " + name);
        return section;
    }
    @DeleteMapping("/api/sections/{id}") @org.springframework.transaction.annotation.Transactional
    @ResponseStatus(HttpStatus.NO_CONTENT) public void delete(@PathVariable long id) {
        var section=sections.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,"Section not found"));
        if(section.getName().equalsIgnoreCase("Uncategorized"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"The Uncategorized section cannot be deleted");
        jdbc.update("INSERT INTO sections(name) VALUES ('Uncategorized') ON CONFLICT DO NOTHING");
        int moved=jdbc.update("UPDATE products SET category='Uncategorized' WHERE lower(category)=lower(?)",section.getName());
        sections.delete(section);
        audit.record("SECTION_DELETED","SECTION",id,"Deleted " + section.getName() + "; moved " + moved + " products to Uncategorized");
    }
}
