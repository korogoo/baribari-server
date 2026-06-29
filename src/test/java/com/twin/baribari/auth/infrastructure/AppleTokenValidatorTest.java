package com.twin.baribari.auth.infrastructure;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.twin.baribari.auth.domain.SocialProfile;
import com.twin.baribari.auth.domain.exception.InvalidAppleTokenException;
import io.jsonwebtoken.Jwts;
import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

class AppleTokenValidatorTest {

    @RegisterExtension
    static WireMockExtension wireMock = WireMockExtension.newInstance().build();

    private static final String KID = "test-key-id";
    private static final String ISSUER = "https://appleid.apple.com";
    private static final String AUDIENCE = "com.twin.baribari";
    private static final String SUBJECT = "000123.apple-user-id";
    private static final String EMAIL = "user@example.com";

    private KeyPair keyPair;
    private AppleTokenValidator validator;

    @BeforeEach
    void setUp() throws Exception {
        keyPair = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        validator = new AppleTokenValidator(
            wireMock.baseUrl() + "/auth/keys",
            ISSUER,
            AUDIENCE
        );
    }

    @Nested
    @DisplayName("Apple 서버에서 반환한 identityToken 을 검증하여 회원 정보를 파싱한다")
    class Validate {

        @Test
        void 유효한_토큰이면_socialId와_email을_반환한다() throws Exception {
            // given
            wireMock.stubFor(get("/auth/keys")
                .willReturn(okJson(makeJwks())));
            final String token = makeToken(
                SUBJECT,
                EMAIL,
                new Date(System.currentTimeMillis() + 60_000)
            );

            // when
            final SocialProfile profile = validator.validate(token);

            // then
            assertThat(profile.socialId()).isEqualTo(SUBJECT);
            assertThat(profile.email()).isEqualTo(EMAIL);
        }

        @Test
        void 만료된_토큰이면_예외를_던진다() throws Exception {
            // given
            wireMock.stubFor(get("/auth/keys")
                .willReturn(okJson(makeJwks())));
            final String expiredToken = makeToken(
                SUBJECT,
                EMAIL,
                new Date(System.currentTimeMillis() - 1_000)
            );

            // when & then
            assertThatThrownBy(() -> validator.validate(expiredToken))
                .isInstanceOf(InvalidAppleTokenException.class);
        }

        @Test
        void kid가_일치하는_키가_없으면_예외를_던진다() throws Exception {
            // given: JWKS에 다른 kid의 키만 있음
            final String otherKwks = makeJwks("other-kid");
            wireMock.stubFor(get("/auth/keys")
                .willReturn(okJson(otherKwks)));
            final String token = makeToken(
                SUBJECT,
                EMAIL,
                new Date(System.currentTimeMillis() + 60_000)
            );

            // when & then
            assertThatThrownBy(() -> validator.validate(token))
                .isInstanceOf(InvalidAppleTokenException.class);
        }

        @Test
        void iss가_다르면_예외를_던진다() throws Exception {
            // given
            wireMock.stubFor(get("/auth/keys")
                .willReturn(okJson(makeJwks())));
            final String token = Jwts.builder()
                .header().keyId(KID).and()
                .subject(SUBJECT)
                .claim("email", EMAIL)
                .issuer("https://fake.issuer.com")
                .audience().add(AUDIENCE).and()
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(keyPair.getPrivate())
                .compact();

            // when & then
            assertThatThrownBy(() -> validator.validate(token))
                .isInstanceOf(InvalidAppleTokenException.class);
        }

        @Test
        void aud가_다르면_예외를_던진다() throws Exception {
            // given
            wireMock.stubFor(get("/auth/keys")
                .willReturn(okJson(makeJwks())));
            final String token = Jwts.builder()
                .header().keyId(KID).and()
                .subject(SUBJECT)
                .claim("email", EMAIL)
                .issuer(ISSUER)
                .audience().add("com.other.app").and()
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(keyPair.getPrivate())
                .compact();

            // when & then
            assertThatThrownBy(() -> validator.validate(token))
                .isInstanceOf(InvalidAppleTokenException.class);
        }
    }

    private String makeToken(final String subject, final String email, final Date expiration) {
        return Jwts.builder()
            .header().keyId(KID).and()
            .subject(subject)
            .claim("email", email)
            .issuer(ISSUER)
            .audience().add(AUDIENCE).and()
            .expiration(expiration)
            .signWith(keyPair.getPrivate())
            .compact();
    }

    private String makeJwks() throws Exception {
        return makeJwks(KID);
    }

    private String makeJwks(final String kid) throws Exception {
        final RSAPublicKey pub = (RSAPublicKey) keyPair.getPublic();
        final Map<String, Object> key = Map.of(
            "kty", "RSA",
            "kid", kid,
            "use", "sig",
            "alg", "RS256",
            "n", base64Url(pub.getModulus()),
            "e", base64Url(pub.getPublicExponent())
        );
        return new ObjectMapper()
            .writeValueAsString(Map.of(
                "keys", List.of(key)
            ));
    }

    private String base64Url(final BigInteger value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray());
    }
}
