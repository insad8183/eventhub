package com.eventhub.user.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Test unitaire pur de l'entité : pas de Spring, pas de base de données. */
class UserTest {

    @ParameterizedTest
    @ValueSource(strings = {"771234567", "77 123 45 67", "+221771234567", "+221 77 123 45 67"})
    void registerNormaliseLeTelephone(String saisie) {
        User user = User.register("kc-1", "Awa", "Diop", "awa@gmail.com", saisie);

        assertThat(user.getPhone()).isEqualTo("+221771234567");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void unTelephoneVideDevientNull(String saisie) {
        User user = User.register("kc-1", "Awa", "Diop", "awa@gmail.com", saisie);

        assertThat(user.getPhone()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"00221771234567", "731234567", "77123", "+33612345678", "abcdefghi"})
    void unTelephoneInvalideEstRefuse(String saisie) {
        User user = User.register("kc-1", "Awa", "Diop", "awa@gmail.com", null);

        assertThatThrownBy(() -> user.changePhone(saisie))
                .isInstanceOf(InvalidUserDataException.class);
        assertThat(user.getPhone()).isNull(); // l'ancienne valeur n'a pas été écrasée
    }

    @Test
    void registerRefuseUnChampObligatoireManquant() {
        assertThatNullPointerException()
                .isThrownBy(() -> User.register(null, "Awa", "Diop", "awa@gmail.com", null))
                .withMessage("keycloakId");
    }

    @Test
    void changePhoneAppliqueLaMemeNormalisation() {
        User user = User.register("kc-1", "Awa", "Diop", "awa@gmail.com", null);

        user.changePhone("78 765 43 21");

        assertThat(user.getPhone()).isEqualTo("+221787654321");
    }

    @Test
    void renameRetireLesEspacesAutour() {
        User user = User.register("kc-1", "  Awa  ", " Diop ", "awa@gmail.com", null);

        assertThat(user.getFirstName()).isEqualTo("Awa");
        assertThat(user.getLastName()).isEqualTo("Diop");
    }

    @Test
    void renameRefuseUnNomNullVideOuTropLong() {
        User user = User.register("kc-1", "Awa", "Diop", "awa@gmail.com", null);

        assertThatThrownBy(() -> user.rename(null, "Diop")).isInstanceOf(InvalidUserDataException.class);
        assertThatThrownBy(() -> user.rename("   ", "Diop")).isInstanceOf(InvalidUserDataException.class);
        assertThatThrownBy(() -> user.rename("Awa", "x".repeat(User.NAME_MAX_LENGTH + 1)))
                .isInstanceOf(InvalidUserDataException.class);
    }

    @Test
    void toStringNAfficheNiEmailNiTelephone() {
        User user = User.register("kc-1", "Awa", "Diop", "awa@gmail.com", "771234567");

        assertThat(user.toString())
                .doesNotContain("awa@gmail.com")
                .doesNotContain("771234567");
    }
}
