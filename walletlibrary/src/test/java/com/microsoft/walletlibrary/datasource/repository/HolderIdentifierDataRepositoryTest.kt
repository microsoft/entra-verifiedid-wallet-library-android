// Copyright (c) Microsoft Corporation. All rights reserved

package com.microsoft.walletlibrary.datasource.repository

import com.microsoft.walletlibrary.datasource.db.dao.HolderIdentifierDataDao
import com.microsoft.walletlibrary.datasource.db.entities.HolderIdentifierData
import com.microsoft.walletlibrary.did.sdk.IdentifierService
import com.microsoft.walletlibrary.did.sdk.VerifiableCredentialSdk
import com.microsoft.walletlibrary.did.sdk.credential.service.protectors.JwsHeaderFormatter
import com.microsoft.walletlibrary.did.sdk.crypto.keyStore.EncryptedKeyStore
import com.microsoft.walletlibrary.did.sdk.datasource.db.SdkDatabase
import com.nimbusds.jose.crypto.ECDSAVerifier
import com.nimbusds.jose.jwk.Curve
import com.nimbusds.jose.jwk.JWK
import com.nimbusds.jose.jwk.gen.ECKeyGenerator
import com.nimbusds.jose.util.Base64URL
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import org.assertj.core.api.Assertions.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HolderIdentifierDataRepositoryTest {
    private val dao = mockk<HolderIdentifierDataDao>()
    private val keyStore = mockk<EncryptedKeyStore>()

    @Before
    fun setUp() {
        val service = mockk<IdentifierService>()
        val database = mockk<SdkDatabase>()
        mockkStatic(VerifiableCredentialSdk::class)
        every { VerifiableCredentialSdk.identifierService } returns service
        every { service.getDatabase() } returns database
        every { service.getKeyStore() } returns keyStore
        every { database.holderIdentifierDataDao() } returns dao
    }

    @After
    fun tearDown() {
        unmockkStatic(VerifiableCredentialSdk::class)
    }

    @Test
    fun `new main holder still uses and persists P-256`() = runBlocking<Unit> {
        val privateKey = slot<JWK>()
        val savedHolder = slot<HolderIdentifierData>()
        coEvery { dao.queryAllHolderIdentifiers() } returns emptyList()
        coEvery { dao.insert(capture(savedHolder)) } returns Unit
        every { keyStore.storeKey(any(), capture(privateKey)) } returns Unit

        val holder = HolderIdentifierDataRepository().getMainHolderIdentifier()

        assertThat(holder.algorithm).isEqualTo("ES256")
        assertThat(privateKey.captured.toECKey().curve).isEqualTo(Curve.P_256)
        assertThat(savedHolder.captured.algorithm).isEqualTo("ES256")
        assertThat(savedHolder.captured.id).isEqualTo(holder.id)
    }

    @Test
    fun `existing P-256 main holder is preserved and signs after JWK JSON round trip`() = runBlocking {
        val existing = HolderIdentifierData("key-id", "did:jwk:existing", "did:jwk", "ES256", "0")
        val privateKey = ECKeyGenerator(Curve.P_256).keyID(existing.keyId).generate()
        val storedKeyJson = privateKey.toJSONString()
        coEvery { dao.queryAllHolderIdentifiers() } returns listOf(existing)
        every { keyStore.getKey(existing.keyId) } answers { JWK.parse(storedKeyJson) }

        val holder = HolderIdentifierDataRepository().getMainHolderIdentifier()

        assertThat(holder.algorithm).isEqualTo("ES256")
        assertThat(holder.id).isEqualTo(existing.id)
        val payload = "restored holder payload".toByteArray()
        val signature = Base64URL.encode(holder.sign(payload))
        assertThat(
            ECDSAVerifier(privateKey.toPublicJWK()).verify(
                JwsHeaderFormatter.formatHeader(holder),
                payload,
                signature
            )
        ).isTrue()
        coVerify(exactly = 0) { dao.insert(any()) }
        verify(exactly = 0) { keyStore.storeKey(any(), any()) }
    }
}
