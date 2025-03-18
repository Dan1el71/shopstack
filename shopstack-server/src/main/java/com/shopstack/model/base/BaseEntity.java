package com.shopstack.model.base;

import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.Column;
import jakarta.persistence.EntityListeners;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;
import java.time.LocalDateTime;

/**
 * Parent class for JPA Entities
 */
@Getter
@Setter
@MappedSuperclass
@EntityListeners(AuditingEntityListener.class)
public class BaseEntity {

    /**
     * Entity's id.
     */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Entity creation timestamp.
     */
    @CreatedDate
    @Column(nullable = true, updatable = false)
    private LocalDateTime createdAt;

    /**
     * Entity last modification timestamp.
     */
    @LastModifiedDate
    @Column(nullable = true)
    private LocalDateTime updatedAt;

    /**
     * User who created the entity.
     */
    @CreatedBy
    @Column(nullable = true, updatable = false)
    private String createdBy;

    /**
     * User who last modified the entity.
     */
    @LastModifiedBy
    @Column(nullable = true)
    private String updatedBy;
}
