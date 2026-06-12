package com.vpsconsulting.creditos.service

import com.vpsconsulting.creditos.domain.PartnerAccount
import com.vpsconsulting.creditos.dto.BalanceSnapshot
import com.vpsconsulting.creditos.repository.PartnerAccountRepository
import org.springframework.cache.annotation.CacheEvict
import org.springframework.cache.annotation.Cacheable
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

@Service
class PartnerAccountService(
    private val partnerAccountRepository: PartnerAccountRepository
) {

    @Transactional
    @Cacheable(cacheNames = ["partner-balance"], key = "#partnerId")
    fun getBalanceSnapshot(partnerId: UUID): BalanceSnapshot {
        val account = loadOrCreate(partnerId)
        return account.toSnapshot()
    }

    @Transactional
    fun getOrCreateAccount(partnerId: UUID): PartnerAccount = loadOrCreate(partnerId)

    @Transactional
    fun getAccountForUpdate(partnerId: UUID): PartnerAccount {
        return partnerAccountRepository.findByPartnerIdForUpdate(partnerId)
            .orElseGet {
                partnerAccountRepository.save(PartnerAccount(partnerId = partnerId))
            }
    }

    @CacheEvict(cacheNames = ["partner-balance"], key = "#partnerId")
    fun evictBalanceCache(partnerId: UUID) {
        // Cache eviction via annotation
    }

    fun touchAccount(account: PartnerAccount) {
        account.updatedAt = Instant.now()
    }

    private fun loadOrCreate(partnerId: UUID): PartnerAccount {
        return partnerAccountRepository.findById(partnerId)
            .orElseGet {
                partnerAccountRepository.save(PartnerAccount(partnerId = partnerId))
            }
    }

    private fun PartnerAccount.toSnapshot() = BalanceSnapshot(
        partnerId = partnerId,
        balance = balance,
        updatedAt = updatedAt
    )
}
