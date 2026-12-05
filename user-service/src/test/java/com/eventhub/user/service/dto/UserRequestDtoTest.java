package com.eventhub.user.service.dto;

import com.eventhub.user.domain.UtilisateurRole;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Normalisation de l'email et règles de validation du DTO, testées avec un vrai Validator (sans Spring). */
class UserRequestDtoTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void createValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        factory.close();
    }

    @Test
    void lEmailEstMisEnMinusculesEtSansEspaces() {
        UserRequestDto dto = request("  Alice@Gmail.COM ", "Secret@123");

        assertThat(dto.email()).isEqualTo("alice@gmail.com");
    }

    @Test
    void unEmailNullResteNullPourQueNotBlankLeRejette() {
        assertThat(request(null, "Secret@123").email()).isNull();
    }

    @Test
    void toStringNAfficheJamaisLeMotDePasse() {
        assertThat(request("alice@gmail.com", "Secret@123").toString())
                .doesNotContain("Secret@123")
                .contains("password='****'");
    }

    @Test
    void uneRequeteCorrecteEstValide() {
        assertThat(validator.validate(request("alice@gmail.com", "Secret@123"))).isEmpty();
    }

    @Test
    void unEmailDePlusDe255CaracteresEstRefuse() {
        String email = "a".repeat(250) + "@gmail.com"; // 260 caractères, format valide

        assertThat(invalidFields(request(email, "Secret@123"))).contains("email");
    }

    @Test
    void unMotDePasseValideAvecUnRetourALaLigneEstAccepte() {
        assertThat(invalidFields(request("alice@gmail.com", "Secret@123\nabc"))).doesNotContain("password");
    }

    @Test
    void unMotDePasseSansMajusculeEstRefuse() {
        assertThat(invalidFields(request("alice@gmail.com", "secret@123"))).contains("password");
    }

    @Test
    void unTelephoneVideDevientNullEtLaRequeteResteValide() {
        UserRequestDto dto = new UserRequestDto("Alice", "Martin", "alice@gmail.com", "", "Secret@123", "Secret@123", null);

        assertThat(dto.phone()).isNull();
        assertThat(validator.validate(dto)).isEmpty();
    }

    @Test
    void lesEspacesAutourDuPrenomEtDuNomSontRetires() {
        UserRequestDto dto = new UserRequestDto("  Alice ", " Martin  ", "alice@gmail.com", null, "Secret@123", "Secret@123", null);

        assertThat(dto.firstName()).isEqualTo("Alice");
        assertThat(dto.lastName()).isEqualTo("Martin");
    }

    @Test
    void sansRoleChoisiLUtilisateurEstUnParticipant() {
        assertThat(request("alice@gmail.com", "Secret@123").utilisateurRole()).isEqualTo(UtilisateurRole.USER);
    }

    private static Set<String> invalidFields(UserRequestDto dto) {
        Set<ConstraintViolation<UserRequestDto>> violations = validator.validate(dto);
        return violations.stream()
                .map(v -> v.getPropertyPath().toString())
                .collect(java.util.stream.Collectors.toSet());
    }

    private static UserRequestDto request(String email, String password) {
        return new UserRequestDto("Alice", "Martin", email, "771234567", password, password, null);
    }
}
