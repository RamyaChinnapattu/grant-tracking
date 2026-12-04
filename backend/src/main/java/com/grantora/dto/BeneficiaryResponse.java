package com.grantora.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record BeneficiaryResponse(
        Long id,
        Long userId,
        String fullName,
        String email,
        String phone,
        LocalDate dateOfBirth,
        BigDecimal annualIncome,
        String address,
        String state,
        String district,
        String category,
        Long stateId,
        Long districtId,
        String districtCode
) {
    public BeneficiaryResponse(
            Long id,
            Long userId,
            String fullName,
            String email,
            String phone,
            LocalDate dateOfBirth,
            BigDecimal annualIncome,
            String address,
            String state,
            String district,
            String category) {
        this(id, userId, fullName, email, phone, dateOfBirth, annualIncome, address, state, district, category, null, null, null);
    }
}
