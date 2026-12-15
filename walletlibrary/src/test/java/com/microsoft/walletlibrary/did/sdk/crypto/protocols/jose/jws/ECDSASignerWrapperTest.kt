// Copyright (c) Microsoft Corporation. All rights reserved

package com.microsoft.walletlibrary.did.sdk.crypto.protocols.jose.jws

import com.microsoft.walletlibrary.identifier.HolderIdentifier
import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.JWSHeader
import com.nimbusds.jose.crypto.ECDSASigner
import com.nimbusds.jose.jwk.Curve
import com.nimbusds.jose.jwk.gen.ECKeyGenerator
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class ECDSASignerWrapperTest(private val curve: Curve, private val algorithm: JWSAlgorithm) {
    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0} with {1}")
        fun parameters() = listOf(
            arrayOf(Curve.P_256, JWSAlgorithm.ES256),
            arrayOf(Curve.P_384, JWSAlgorithm.ES384),
            arrayOf(Curve.P_521, JWSAlgorithm.ES512)
        )
    }

    @Test
    fun `sign token using holder identifier and verify signature`() {
        val key = ECKeyGenerator(curve).generate()
        val signer = ECDSASigner(key)
        val header = JWSHeader(algorithm)
        val holderIdentifier = mockk<HolderIdentifier>()
        every { holderIdentifier.sign(any()) } answers {
            signer.sign(header, firstArg<ByteArray>()).decode()
        }
        val token = JwsToken("test payload", header)

        val serialized = token.sign(holderIdentifier)

        val signedToken = JwsToken.deserialize(serialized)
        assertThat(signedToken.verify(listOf(key.toPublicJWK()))).isTrue()
        assertThat(signedToken.content()).isEqualTo(token.content())
    }
}
