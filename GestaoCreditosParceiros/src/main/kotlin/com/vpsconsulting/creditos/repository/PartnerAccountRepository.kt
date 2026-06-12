package com.vpsconsulting.creditos.repository

import com.vpsconsulting.creditos.domain.PartnerAccount
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.Optional
import java.util.UUID

interface PartnerAccountRepository : JpaRepository<PartnerAccount, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PartnerAccount p WHERE p.partnerId = :partnerId")
    fun findByPartnerIdForUpdate(@Param("partnerId") partnerId: UUID): Optional<PartnerAccount>
}
