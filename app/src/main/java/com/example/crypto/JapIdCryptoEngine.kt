package com.example.crypto

import com.example.domain.CredentialIssuer
import com.example.domain.CredentialProof
import com.example.domain.CredentialSubject
import com.example.domain.CredentialVerificationCheck
import com.example.domain.DisclosedClaimEntry
import com.example.domain.JapIdCredentialSummary
import com.example.domain.JapIdIdentity
import com.example.domain.JapIdPolygon
import com.example.domain.OwnershipChallenge
import com.example.domain.OwnershipProof
import com.example.domain.PresentationAuditCheck
import com.example.domain.PresentationAuditResult
import com.example.domain.PresentationProof
import com.example.domain.TrustedIssuer
import com.example.domain.VerifiableCredentialDocument
import com.example.domain.VerifiablePresentation
import com.example.domain.WalletConnectionMode
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.time.Instant
import java.util.Base64

object JapIdCryptoEngine {
    val COMPROMISED_ISSUER_ADDRESSES = setOf(
        "0x70997970c51812dc3a010c7d01b50e0d17dc79c8",
        "0x3c44cdddb6a900fa2b585dd299e03d12fa4293bc"
    )

    private val consumedNonces = mutableSetOf<String>()

    fun sanitizeTrustedIssuers(issuers: List<TrustedIssuer>): List<TrustedIssuer> =
        issuers.filter {
            KeccakAndAddress.isValidAddress(it.address) &&
                it.address.lowercase() !in COMPROMISED_ISSUER_ADDRESSES
        }

    fun buildOwnershipChallenge(
        identity: JapIdIdentity,
        domain: String = "app.jap-id.android"
    ): OwnershipChallenge {
        val now = System.currentTimeMillis() / 1000L
        val expiresAt = now + 300L
        val nonce = KeccakAndAddress.randomHex(16)
        val challengeId = "chl_${KeccakAndAddress.randomHex(8)}"
        val message = listOf(
            "JAP ID — Polygon Proof of Wallet Control",
            "Domain: $domain",
            "Network: ${JapIdPolygon.NETWORK_NAME} (Chain ID ${JapIdPolygon.CHAIN_ID})",
            "DID: ${identity.did}",
            "Address: ${identity.address}",
            "Challenge ID: $challengeId",
            "Nonce: $nonce",
            "Issued At: ${Instant.ofEpochSecond(now)}",
            "Expires At: ${Instant.ofEpochSecond(expiresAt)}"
        ).joinToString("\n")

        return OwnershipChallenge(
            challengeId = challengeId,
            domain = domain,
            chainId = JapIdPolygon.CHAIN_ID,
            did = identity.did,
            address = identity.address,
            nonce = nonce,
            issuedAtEpochSeconds = now,
            expiresAtEpochSeconds = expiresAt,
            message = message
        )
    }

    fun signAndVerifyChallenge(
        identity: JapIdIdentity,
        challenge: OwnershipChallenge,
        hdAccount: DerivedHdAccount?
    ): OwnershipProof {
        require(challenge.chainId == JapIdPolygon.CHAIN_ID) {
            "Wrong chain ID: JAP ID requires Polygon mainnet (eip155:137)."
        }
        require(challenge.nonce !in consumedNonces) {
            "Challenge nonce already consumed. Generate a fresh nonce to prevent replay."
        }
        val now = System.currentTimeMillis() / 1000L
        require(now <= challenge.expiresAtEpochSeconds) {
            "Challenge expired. Generate a fresh challenge nonce before signing."
        }
        require(identity.connectionMode == WalletConnectionMode.LOCAL_HD_KEY) {
            "Watch-only addresses cannot sign challenges. Create or import a non-custodial HD phrase."
        }
        require(hdAccount != null && hdAccount.addressLower.equals(identity.address, ignoreCase = true)) {
            "Local HD signer is locked in memory. Unlock or re-import your recovery phrase to sign."
        }

        val signature = Bip39HdWallet.signPersonalMessage(challenge.message, hdAccount.privateKeyBytes)
        val recovered = Bip39HdWallet.recoverMessageAddress(challenge.message, signature).orEmpty()
        val isVerified = recovered.equals(identity.address, ignoreCase = true)
        if (isVerified) {
            consumedNonces.add(challenge.nonce)
        }

        return OwnershipProof(
            challengeId = challenge.challengeId,
            nonce = challenge.nonce,
            message = challenge.message,
            signature = signature,
            recoveredAddress = recovered.lowercase(),
            verifiedAtEpochSeconds = now,
            expiresAtEpochSeconds = challenge.expiresAtEpochSeconds,
            isVerified = isVerified
        )
    }

    fun canonicalCredentialPayload(doc: VerifiableCredentialDocument): String {
        val typeArr = JSONArray(doc.type)
        val issuerObj = JSONObject().apply {
            put("id", doc.issuer.id)
            put("name", doc.issuer.name)
            put("address", doc.issuer.address.lowercase())
        }
        val sortedClaims = JSONObject()
        doc.credentialSubject.claims.keys.sorted().forEach { k ->
            sortedClaims.put(k, doc.credentialSubject.claims[k])
        }
        val subjectObj = JSONObject().apply {
            put("id", doc.credentialSubject.id.lowercase())
            put("claims", sortedClaims)
        }
        return JSONObject().apply {
            put("id", doc.id)
            put("type", typeArr)
            put("issuer", issuerObj)
            put("issuanceDate", doc.issuanceDate)
            put("expirationDate", doc.expirationDate ?: JSONObject.NULL)
            put("issuedAtEpochSeconds", doc.issuedAtEpochSeconds)
            put("expiresAtEpochSeconds", doc.expiresAtEpochSeconds ?: JSONObject.NULL)
            put("credentialSubject", subjectObj)
        }.toString()
    }

    fun verifyVerifiableCredential(
        doc: VerifiableCredentialDocument,
        activeSubjectDid: String?,
        trustedIssuers: List<TrustedIssuer>,
        revokedIds: List<String>,
        nowEpochSeconds: Long = System.currentTimeMillis() / 1000L
    ): JapIdCredentialSummary {
        val checks = mutableListOf<CredentialVerificationCheck>()
        val issuerAddrLower = doc.issuer.address.lowercase()
        val isCompromised = issuerAddrLower in COMPROMISED_ISSUER_ADDRESSES

        val payload = canonicalCredentialPayload(doc)
        val recovered = Bip39HdWallet.recoverMessageAddress(payload, doc.proof.jwsOrSignature).orEmpty().lowercase()
        val sigValid = !isCompromised &&
            recovered !in COMPROMISED_ISSUER_ADDRESSES &&
            recovered == issuerAddrLower

        checks.add(
            CredentialVerificationCheck(
                check = "signature",
                label = "ECDSA Signature",
                passed = sigValid,
                reason = when {
                    isCompromised || recovered in COMPROMISED_ISSUER_ADDRESSES ->
                        "Rejected: credential signed by a deprecated public V1 test key"
                    sigValid -> "Verified signer ${recovered.take(10)}..."
                    else -> "Signature mismatch or tampered credential payload"
                }
            )
        )

        val matchedIssuer = sanitizeTrustedIssuers(trustedIssuers)
            .firstOrNull { it.address.equals(issuerAddrLower, ignoreCase = true) && it.trusted }
        checks.add(
            CredentialVerificationCheck(
                check = "issuer_trust",
                label = "Issuer Trust",
                passed = matchedIssuer != null && !isCompromised,
                reason = when {
                    isCompromised -> "Rejected: deprecated test issuer is permanently untrusted"
                    matchedIssuer != null -> "Trusted registry match: ${matchedIssuer.name}"
                    else -> "Issuer address is untrusted or absent from configured trusted issuers"
                }
            )
        )

        val subjectMatches = !activeSubjectDid.isNullOrBlank() &&
            doc.credentialSubject.id.equals(activeSubjectDid, ignoreCase = true)
        checks.add(
            CredentialVerificationCheck(
                check = "subject_binding",
                label = "Subject Binding",
                passed = subjectMatches,
                reason = when {
                    subjectMatches -> "Bound to active Polygon DID"
                    !activeSubjectDid.isNullOrBlank() ->
                        "Issued for ${doc.credentialSubject.id.take(24)}..., not active DID"
                    else -> "Create or import a Polygon DID to bind subject"
                }
            )
        )

        val notExpired = doc.expiresAtEpochSeconds == null || doc.expiresAtEpochSeconds > nowEpochSeconds
        checks.add(
            CredentialVerificationCheck(
                check = "expiry",
                label = "Validity Window",
                passed = notExpired,
                reason = when {
                    notExpired && doc.expiresAtEpochSeconds != null ->
                        "Valid until ${Instant.ofEpochSecond(doc.expiresAtEpochSeconds).toString().take(10)}"
                    notExpired -> "No expiration set"
                    else -> "Expired on ${Instant.ofEpochSecond(doc.expiresAtEpochSeconds ?: 0L).toString().take(10)}"
                }
            )
        )

        val notRevoked = doc.id !in revokedIds
        checks.add(
            CredentialVerificationCheck(
                check = "revocation",
                label = "Revocation Status",
                passed = notRevoked,
                reason = if (notRevoked) "Active (not revoked)" else "Credential ID found on revocation list"
            )
        )

        val credType = doc.type.firstOrNull { it != "VerifiableCredential" } ?: doc.type.firstOrNull() ?: "Credential"
        return JapIdCredentialSummary(
            id = doc.id,
            credentialType = credType,
            issuerName = doc.issuer.name,
            issuerDid = doc.issuer.id,
            issuerAddress = doc.issuer.address,
            subjectDid = doc.credentialSubject.id,
            issuedAtEpochSeconds = doc.issuedAtEpochSeconds,
            expiresAtEpochSeconds = doc.expiresAtEpochSeconds,
            isVerified = checks.all { it.passed },
            verificationDetails = checks
        )
    }

    fun canonicalPresentationMessage(
        holder: String,
        verifierDomain: String,
        challengeNonce: String,
        createdAtEpochSeconds: Long,
        disclosedClaims: Map<String, DisclosedClaimEntry>,
        sourceCredentialIds: List<String>
    ): String {
        val claimsJson = JSONObject()
        disclosedClaims.forEach { (k, v) ->
            claimsJson.put(
                k,
                JSONObject().apply {
                    put("value", v.value)
                    put("credentialId", v.credentialId)
                    put("issuerName", v.issuerName)
                }
            )
        }
        return listOf(
            "JAP VERIFY — Selective Disclosure Presentation",
            "Holder DID: $holder",
            "Verifier Domain: $verifierDomain",
            "Challenge Nonce: $challengeNonce",
            "Timestamp: $createdAtEpochSeconds",
            "Disclosed Claims: $claimsJson",
            "Source Credentials: ${sourceCredentialIds.joinToString(",")}"
        ).joinToString("\n")
    }

    fun createSignedPresentation(
        identity: JapIdIdentity,
        verifierDomain: String,
        disclosedClaims: Map<String, DisclosedClaimEntry>,
        sourceCredentialIds: List<String>,
        hdAccount: DerivedHdAccount?
    ): VerifiablePresentation {
        require(identity.connectionMode == WalletConnectionMode.LOCAL_HD_KEY) {
            "Watch-only identity cannot sign presentations. Connect a signing wallet."
        }
        require(hdAccount != null && hdAccount.addressLower.equals(identity.address, ignoreCase = true)) {
            "Local HD signer is locked. Re-import recovery phrase to sign presentation."
        }
        val now = System.currentTimeMillis() / 1000L
        val nonce = KeccakAndAddress.randomHex(12)
        val msg = canonicalPresentationMessage(
            holder = identity.did,
            verifierDomain = verifierDomain,
            challengeNonce = nonce,
            createdAtEpochSeconds = now,
            disclosedClaims = disclosedClaims,
            sourceCredentialIds = sourceCredentialIds
        )
        val signature = Bip39HdWallet.signPersonalMessage(msg, hdAccount.privateKeyBytes)
        return VerifiablePresentation(
            holder = identity.did,
            verifierDomain = verifierDomain,
            challengeNonce = nonce,
            createdAtEpochSeconds = now,
            disclosedClaims = disclosedClaims,
            sourceCredentialIds = sourceCredentialIds,
            proof = PresentationProof(
                verificationMethod = "${identity.did}#controller",
                signature = signature
            )
        )
    }

    fun auditVerifiablePresentation(vp: VerifiablePresentation): PresentationAuditResult {
        val msg = canonicalPresentationMessage(
            holder = vp.holder,
            verifierDomain = vp.verifierDomain,
            challengeNonce = vp.challengeNonce,
            createdAtEpochSeconds = vp.createdAtEpochSeconds,
            disclosedClaims = vp.disclosedClaims,
            sourceCredentialIds = vp.sourceCredentialIds
        )
        val recovered = Bip39HdWallet.recoverMessageAddress(msg, vp.proof.signature).orEmpty().lowercase()
        val expectedAddress = vp.holder.removePrefix("did:pkh:eip155:137:").lowercase()
        val sigOk = recovered.isNotEmpty() && recovered == expectedAddress
        val hasClaims = vp.disclosedClaims.isNotEmpty()
        val isPolygonDid = vp.holder.startsWith("did:pkh:eip155:137:0x")
        val checks = listOf(
            PresentationAuditCheck(
                label = "Polygon DID Format",
                passed = isPolygonDid,
                detail = if (isPolygonDid) vp.holder else "Invalid CAIP-10 / did:pkh Polygon identifier"
            ),
            PresentationAuditCheck(
                label = "Holder Signature",
                passed = sigOk,
                detail = if (sigOk) "Recovered ${recovered.take(10)}... matches holder DID" else "Holder signature invalid or payload modified"
            ),
            PresentationAuditCheck(
                label = "Selective Disclosure Scope",
                passed = hasClaims,
                detail = if (hasClaims) "${vp.disclosedClaims.size} attribute(s) disclosed cleanly" else "No claims disclosed in presentation"
            )
        )
        return PresentationAuditResult(
            isValid = checks.all { it.passed },
            holderDid = vp.holder,
            recoveredAddress = recovered,
            checks = checks
        )
    }

    fun parseScannedVcQrPayload(rawQrText: String): List<VerifiableCredentialDocument> {
        val trimmed = rawQrText.trim()
        require(trimmed.isNotEmpty()) { "QR code payload is empty." }

        val jsonText = when {
            trimmed.startsWith("{") || trimmed.startsWith("[") -> trimmed
            trimmed.lowercase().startsWith("data:application/json") -> {
                val comma = trimmed.indexOf(',')
                require(comma != -1) { "Malformed data:application/json URI" }
                val meta = trimmed.substring(0, comma).lowercase()
                val body = trimmed.substring(comma + 1)
                if (";base64" in meta) decodeBase64UrlToUtf8(body) else URLDecoder.decode(body, "UTF-8")
            }
            Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(trimmed) -> {
                val uri = java.net.URI(trimmed)
                val query = uri.rawQuery.orEmpty()
                val params = query.split("&").mapNotNull {
                    val idx = it.indexOf('=')
                    if (idx > 0) URLDecoder.decode(it.substring(0, idx), "UTF-8") to URLDecoder.decode(it.substring(idx + 1), "UTF-8") else null
                }.toMap()
                val encodedParam = params["vc"] ?: params["credential"] ?: params["data"] ?: params["payload"]
                    ?: throw IllegalArgumentException("URI lacks vc/credential/data parameter.")
                val cand = encodedParam.trim()
                if (cand.startsWith("{") || cand.startsWith("[")) cand else decodeBase64UrlToUtf8(cand)
            }
            Regex("^[A-Za-z0-9_-]{24,}={0,2}$").matches(trimmed) -> decodeBase64UrlToUtf8(trimmed)
            trimmed.startsWith("did:pkh:") -> throw IllegalArgumentException(
                "Scanned a Polygon DID identifier QR, not a Verifiable Credential. Scan a signed VC JSON or JAP ID credential QR."
            )
            else -> throw IllegalArgumentException("QR code does not contain a recognized JAP ID Verifiable Credential.")
        }

        val parsedAny = if (jsonText.trim().startsWith("[")) JSONArray(jsonText) else JSONObject(jsonText)
        val docs = mutableListOf<VerifiableCredentialDocument>()

        fun tryParseDoc(obj: JSONObject?): VerifiableCredentialDocument? {
            if (obj == null) return null
            val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return null
            val typeArr = obj.optJSONArray("type") ?: return null
            val types = (0 until typeArr.length()).map { typeArr.getString(it) }
            val issuerObj = obj.optJSONObject("issuer") ?: return null
            val subjectObj = obj.optJSONObject("credentialSubject") ?: return null
            val claimsObj = subjectObj.optJSONObject("claims") ?: return null
            val proofObj = obj.optJSONObject("proof") ?: return null
            val sig = proofObj.optString("jwsOrSignature")
            if (!sig.startsWith("0x")) return null
            val claimsMap = mutableMapOf<String, String>()
            claimsObj.keys().forEach { k -> claimsMap[k] = claimsObj.opt(k)?.toString().orEmpty() }
            return VerifiableCredentialDocument(
                id = id,
                type = types,
                issuer = CredentialIssuer(
                    id = issuerObj.optString("id"),
                    name = issuerObj.optString("name"),
                    address = issuerObj.optString("address")
                ),
                issuanceDate = obj.optString("issuanceDate", Instant.now().toString()),
                expirationDate = obj.optString("expirationDate").takeIf { it.isNotBlank() && it != "null" },
                issuedAtEpochSeconds = obj.optLong("issuedAtEpochSeconds", System.currentTimeMillis() / 1000L),
                expiresAtEpochSeconds = if (obj.isNull("expiresAtEpochSeconds")) null else obj.optLong("expiresAtEpochSeconds"),
                credentialSubject = CredentialSubject(
                    id = subjectObj.optString("id"),
                    claims = claimsMap
                ),
                proof = CredentialProof(
                    type = proofObj.optString("type", "Eip191PersonalSign2024"),
                    created = proofObj.optString("created", Instant.now().toString()),
                    verificationMethod = proofObj.optString("verificationMethod"),
                    proofPurpose = proofObj.optString("proofPurpose", "assertionMethod"),
                    jwsOrSignature = sig
                )
            )
        }

        when (parsedAny) {
            is JSONArray -> {
                for (i in 0 until parsedAny.length()) {
                    tryParseDoc(parsedAny.optJSONObject(i))?.let(docs::add)
                }
            }
            is JSONObject -> {
                tryParseDoc(parsedAny)?.let(docs::add)
                listOf("credential", "vc", "verifiableCredential", "credentials").forEach { key ->
                    val single = parsedAny.optJSONObject(key)
                    if (single != null) tryParseDoc(single)?.let(docs::add)
                    val arr = parsedAny.optJSONArray(key)
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            tryParseDoc(arr.optJSONObject(i))?.let(docs::add)
                        }
                    }
                }
                if (docs.isEmpty() && parsedAny.has("did") && !parsedAny.has("proof")) {
                    throw IllegalArgumentException(
                        "Scanned a JAP ID Ecosystem Pass QR. Ask the sender to share a signed Verifiable Credential QR."
                    )
                }
            }
        }
        require(docs.isNotEmpty()) {
            "Scanned JSON is missing required W3C Verifiable Credential fields (id, type, issuer, credentialSubject, proof)."
        }
        return docs
    }

    private fun decodeBase64UrlToUtf8(input: String): String {
        val padded = input.replace('-', '+').replace('_', '/') + "===".substring((input.length + 3) % 4)
        return String(Base64.getDecoder().decode(padded), Charsets.UTF_8)
    }
}
