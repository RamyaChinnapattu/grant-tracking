package com.grantora.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record BeneficiaryRequest(
        LocalDate dateOfBirth,
        BigDecimal annualIncome,
        String address,
        String state,
        String district,
        String category,
        String phone,
        String fullName,
        Long stateId,
        Long districtId
) {
    public BeneficiaryRequest(
            LocalDate dateOfBirth,
            BigDecimal annualIncome,
            String address,
            String state,
            String district,
            String category,
            String phone) {
        this(dateOfBirth, annualIncome, address, state, district, category, phone, null, null, null);
    }

    public BeneficiaryRequest(
            LocalDate dateOfBirth,
            BigDecimal annualIncome,
            String address,
            String state,
            String district,
            String category,
            String phone,
            String fullName) {
        this(dateOfBirth, annualIncome, address, state, district, category, phone, fullName, null, null);
    }
}
