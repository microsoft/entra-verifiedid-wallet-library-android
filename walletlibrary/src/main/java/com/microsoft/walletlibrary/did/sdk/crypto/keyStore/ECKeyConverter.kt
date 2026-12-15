// Copyright (c) Microsoft Corporation. All rights reserved

package com.microsoft.walletlibrary.did.sdk.crypto.keyStore

import com.nimbusds.jose.jwk.Curve
import com.nimbusds.jose.jwk.ECKey
import com.nimbusds.jose.jwk.JWK
import com.nimbusds.jose.jwk.KeyUse
import java.security.KeyPair
import java.security.interfaces.ECPublicKey

/**
 * Returns a Nimbus private JWK built from Java key material, inferring the curve unless supplied.
 */
internal fun KeyPair.toPrivateJwk(
    keyId: String,
    keyUse: KeyUse,
    curve: Curve = Curve.forECParameterSpec((public as ECPublicKey).params)
        ?: throw IllegalArgumentException("Unsupported EC curve")
): JWK {
    return ECKey.Builder(curve, public as ECPublicKey).privateKey(private).keyID(keyId).keyUse(keyUse).build()
}

/**
 * Returns a Nimbus public JWK built from Java key material. Currently hardcoded to SECP256k1.
 */
internal fun KeyPair.toPublicJwk(keyId: String, curve: Curve = Curve.SECP256K1): JWK {
    return ECKey.Builder(curve, public as ECPublicKey).keyID(keyId).build()
}
