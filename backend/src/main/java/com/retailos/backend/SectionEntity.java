package com.retailos.backend;
import jakarta.persistence.*;
@Entity @Table(name="sections")
public class SectionEntity {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(nullable=false, columnDefinition="text") private String name;
    protected SectionEntity() {}
    public SectionEntity(String name) { this.name = name; }
    public Long getId() { return id; }
    public String getName() { return name; }
}
