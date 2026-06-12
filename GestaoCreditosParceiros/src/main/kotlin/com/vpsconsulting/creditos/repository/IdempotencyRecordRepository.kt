package com.vpsconsulting.creditos.repository

import com.vpsconsulting.creditos.domain.IdempotencyRecord
import org.springframework.data.jpa.repository.JpaRepository

interface IdempotencyRecordRepository : JpaRepository<IdempotencyRecord, String>
