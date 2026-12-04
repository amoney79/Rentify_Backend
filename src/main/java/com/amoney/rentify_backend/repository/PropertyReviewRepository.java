package com.amoney.rentify_backend.repository;

import com.amoney.rentify_backend.model.PropertyReview;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface PropertyReviewRepository extends MongoRepository<PropertyReview, Long> {
    List<PropertyReview> findByPropertyIdOrderByCreatedAtDesc(Long propertyId);
}
