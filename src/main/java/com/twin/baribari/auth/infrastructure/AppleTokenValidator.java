package com.twin.baribari.auth.infrastructure;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.twin.baribari.auth.domain.SocialProfile;
import com.twin.baribari.auth.domain.SocialTokenValidator;
import com.twin.baribari.auth.domain.exception.InvalidAppleTokenException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Header;
import io.jsonwebtoken.JwsHeader;
import io.jsonwebtoken.Jwts;
import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.RSAPublicKeySpec;
import java.util.Base64;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class AppleTokenValidator implements SocialTokenValidator {

    private static final String JWKS_KEY_ID = "kid";
    private static final String JWKS_MODULUS = "n";
    private static final String JWKS_EXPONENT = "e";
    private static final String CLAIM_EMAIL = "email";
    private static final String RSA_ALGORITHM = "RSA";

    private final String jwksUrl;
    private final String issuer;
    private final String audience;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    public AppleTokenValidator(
        @Value("${apple.jwks-url}") String jwksUrl,
        @Value("${apple.issuer}") String issuer,
        @Value("${apple.audience}") String audience
    ) {
        this.jwksUrl = jwksUrl;
        this.issuer = issuer;
        this.audience = audience;
        this.httpClient = HttpClient.newHttpClient();
        this.objectMapper = new ObjectMapper();
    }

    @Override
    public SocialProfile validate(final String identityToken) {
        try {
            final Claims claims = Jwts.parser()
                .keyLocator(this::fetchPublicKey)
                .requireIssuer(issuer)
                .requireAudience(audience)
                .build()
                .parseSignedClaims(identityToken)
                .getPayload();

            return new SocialProfile(extractSocialId(claims), extractEmail(claims));
        } catch (InvalidAppleTokenException e) {
            throw e;
        } catch (Exception e) {
            throw new InvalidAppleTokenException();
        }
    }

    private String extractSocialId(final Claims claims) {
        return claims.getSubject();
    }

    private String extractEmail(final Claims claims) {
        return claims.get(CLAIM_EMAIL, String.class);
    }

    private PublicKey fetchPublicKey(final Header header) {
        if (!(header instanceof JwsHeader jwsHeader)) {
            throw new InvalidAppleTokenException();
        }
        try {
            final String kid = jwsHeader.getKeyId();

            final HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(jwksUrl))
                .GET()
                .build();
            final String responseBody = httpClient
                .send(request, HttpResponse.BodyHandlers.ofString())
                .body();

            final JsonNode keys = objectMapper.readTree(responseBody).get("keys");
            for (JsonNode key : keys) {
                if (kid.equals(key.get(JWKS_KEY_ID).asText())) {
                    return buildRsaPublicKey(key);
                }
            }
        } catch (InvalidAppleTokenException e) {
            throw e;
        } catch (Exception e) {
            throw new InvalidAppleTokenException();
        }
        throw new InvalidAppleTokenException();
    }

    private PublicKey buildRsaPublicKey(final JsonNode jwk) throws Exception {
        final byte[] modulus = Base64.getUrlDecoder().decode(jwk.get(JWKS_MODULUS).asText());
        final byte[] exponent = Base64.getUrlDecoder().decode(jwk.get(JWKS_EXPONENT).asText());

        final RSAPublicKeySpec spec = new RSAPublicKeySpec(
            new BigInteger(1, modulus),
            new BigInteger(1, exponent)
        );
        return KeyFactory.getInstance(RSA_ALGORITHM).generatePublic(spec);
    }
}
