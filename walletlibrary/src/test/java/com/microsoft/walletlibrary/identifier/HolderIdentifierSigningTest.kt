// Copyright (c) Microsoft Corporation. All rights reserved

package com.microsoft.walletlibrary.identifier

import com.microsoft.walletlibrary.WalletLibraryFlightProvider
import com.microsoft.walletlibrary.did.sdk.credential.service.protectors.JwsHeaderFormatter
import com.microsoft.walletlibrary.did.sdk.credential.service.validators.JwtValidator
import com.microsoft.walletlibrary.did.sdk.crypto.keyStore.EncryptedKeyStore
import com.microsoft.walletlibrary.did.sdk.crypto.protocols.jose.jws.JwsToken
import com.microsoft.walletlibrary.did.sdk.datasource.repository.IdentifierRepository
import com.microsoft.walletlibrary.did.sdk.identifier.models.identifierdocument.IdentifierResponse
import com.microsoft.walletlibrary.did.sdk.identifier.resolvers.Resolver
import com.microsoft.walletlibrary.did.sdk.util.defaultTestSerializer
import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.crypto.ECDSAVerifier
import com.nimbusds.jose.jwk.Curve
import com.nimbusds.jose.jwk.JWK
import com.nimbusds.jose.jwk.gen.ECKeyGenerator
import com.nimbusds.jose.util.Base64URL
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HolderIdentifierSigningTest {
    @Test
    fun `P-256 holder signs payloads verifiable with a discovered public key`() {
        assertHolderSigning(Curve.P_256, JWSAlgorithm.ES256)
    }

    @Test
    fun `P-384 holder signs payloads verifiable with a discovered public key`() {
        assertHolderSigning(Curve.P_384, JWSAlgorithm.ES384)
    }

    @Test
    fun `P-521 holder signs payloads verifiable with a discovered public key`() {
        assertHolderSigning(Curve.P_521, JWSAlgorithm.ES512)
    }

    private fun assertHolderSigning(curve: Curve, algorithm: JWSAlgorithm) = runBlocking {
        val storedKeys = mutableMapOf<String, String>()
        val keyStore = mockk<EncryptedKeyStore>()
        every { keyStore.storeKey(any(), any()) } answers {
            storedKeys[firstArg()] = secondArg<JWK>().toJSONString()
        }
        every { keyStore.getKey(any()) } answers { JWK.parse(storedKeys.getValue(firstArg())) }
        val creator = EncryptedSharedPreferencesIdentifierCreator(keyStore)
        val holder = creator.createHolderIdentifier(algorithm.name, DidMethod.DID_JWK)
        val publicKey = JWK.parse(Base64URL(holder.id.removePrefix("did:jwk:")).decodeToString())
        assertThat(publicKey.toECKey().curve).isEqualTo(curve)
        assertThat(publicKey.isPrivate).isFalse()
        assertThat(publicKey).isEqualTo(holder.getPublicKey())

        val header = JwsHeaderFormatter.formatHeader(holder)
        val payload = """{"message":"test payload"}""".toByteArray()
        val signature = Base64URL.encode(holder.sign(payload))
        val verifier = ECDSAVerifier(publicKey.toECKey())
        assertThat(verifier.verify(header, payload, signature)).isTrue()
        assertThat(verifier.verify(header, "tampered payload".toByteArray(), signature)).isFalse()

        val restoredHolder = creator.createHolderIdentifier(
            algorithm.name,
            DidMethod.DID_JWK,
            keyId = storedKeys.keys.single()
        )
        assertThat(restoredHolder.id).isEqualTo(holder.id)
        val token = JwsToken.deserialize(
            JwsToken(payload.toString(Charsets.UTF_8), header).sign(restoredHolder)
        )
        val repository = mockk<IdentifierRepository>()
        val resolverUrl = "https://resolver.example.com"
        val flightProvider = WalletLibraryFlightProvider { false }
        val validator = JwtValidator(Resolver(resolverUrl, repository, flightProvider), flightProvider)
        coEvery { repository.resolveIdentifier(resolverUrl, holder.id) } returns
            Result.success(discoveryResponse(holder, publicKey))

        assertThat(validator.verifySignature(token)).isTrue()

        val unrelatedPublicKey = ECKeyGenerator(curve).generate().toPublicJWK()
        coEvery { repository.resolveIdentifier(resolverUrl, holder.id) } returns
            Result.success(discoveryResponse(holder, unrelatedPublicKey))

        assertThat(validator.verifySignature(token)).isFalse()
    }

    private fun discoveryResponse(holder: HolderIdentifier, publicKey: JWK): IdentifierResponse {
        val response = """
            {
                "didDocument": {
                    "id": "${holder.id}",
                    "verificationMethod": [{
                        "id": "${holder.id}#${holder.keyReference}",
                        "controller": "${holder.id}",
                        "type": "JsonWebKey2020",
                        "publicKeyJwk": ${publicKey.toJSONString()}
                    }]
                }
            }
        """.trimIndent()
        return defaultTestSerializer.decodeFromString(IdentifierResponse.serializer(), response)
    }
}
