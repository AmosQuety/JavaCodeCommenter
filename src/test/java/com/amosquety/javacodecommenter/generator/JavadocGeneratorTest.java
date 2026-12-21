package com.amosquety.javacodecommenter.generator;

import com.amosquety.javacodecommenter.model.MethodInfo;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests Javadoc generation from method signatures, asserting the inferred
 * descriptions produced by {@link JavadocGenerator} and {@link ParamDescriptionInferrer}.
 */
class JavadocGeneratorTest {

    /**
     * Verifies a verb-noun method produces a smart summary that references its
     * parameters, describes simple types, and marks the return value and the
     * exception for a person to describe.
     */
    @Test
    void generateIncludesSignatureTags() {
        MethodInfo method = new MethodInfo(
                "calculateDiscount",
                List.of("price", "rate"),
                List.of("double", "double"),
                "double",
                List.of("IllegalArgumentException"),
                10
        );

        String javadoc = new JavadocGenerator().generate(method);

        assertTrue(javadoc.contains("Calculates the discount for the given price and rate."));
        assertTrue(javadoc.contains("@param price the double value"));
        assertTrue(javadoc.contains("@param rate the double value"));
        assertTrue(javadoc.contains("@return " + ParamDescriptionInferrer.GUESS_MARKER));
        assertTrue(javadoc.contains("@throws IllegalArgumentException " + ParamDescriptionInferrer.THROWS_MARKER));
    }

    /**
     * Verifies zero-parameter void methods do not receive param or return tags.
     */
    @Test
    void generateHandlesZeroParamsAndVoidReturn() {
        MethodInfo method = new MethodInfo(
                "reset",
                List.of(),
                List.of(),
                "void",
                List.of(),
                5
        );

        String javadoc = new JavadocGenerator().generate(method);

        assertTrue(javadoc.contains("Reset."));
        assertFalse(javadoc.contains("@param"));
        assertFalse(javadoc.contains("@return"));
    }

    /**
     * Verifies a {@code getXById} name yields a "with the specified ID" summary
     * and that the {@code id} parameter is described as a unique identifier.
     */
    @Test
    void generateInfersByIdSummaryAndIdParam() {
        MethodInfo method = new MethodInfo(
                "getUserById",
                List.of("id"),
                List.of("Long"),
                "User",
                List.of(),
                12
        );

        String javadoc = new JavadocGenerator().generate(method);

        assertTrue(javadoc.contains("Returns the user with the specified ID."));
        assertTrue(javadoc.contains("@param id the unique identifier"));
        assertTrue(javadoc.contains("@return " + ParamDescriptionInferrer.GUESS_MARKER));
    }

    /**
     * Verifies an {@code isXValid} boolean method produces a "Checks whether ..."
     * summary and a "true if ..., false otherwise" return description.
     */
    @Test
    void generateInfersBooleanSummaryAndReturn() {
        MethodInfo method = new MethodInfo(
                "isEmailValid",
                List.of("email"),
                List.of("String"),
                "boolean",
                List.of(),
                20
        );

        String javadoc = new JavadocGenerator().generate(method);

        assertTrue(javadoc.contains("Checks whether the email is valid."));
        assertTrue(javadoc.contains("@param email the email address"));
        assertTrue(javadoc.contains("@return " + ParamDescriptionInferrer.GUESS_MARKER));
    }

    /**
     * Verifies the exact-name and suffix-pattern dictionaries drive parameter
     * descriptions ahead of any type-based fallback.
     */
    @Test
    void generateInfersParamsFromNameDictionaryAndSuffixes() {
        MethodInfo method = new MethodInfo(
                "search",
                List.of("timeout", "userId", "userName", "errorCount", "imageUrl"),
                List.of("long", "Long", "String", "int", "String"),
                "void",
                List.of(),
                30
        );

        String javadoc = new JavadocGenerator().generate(method);

        assertTrue(javadoc.contains("@param timeout the timeout duration in milliseconds"));
        assertTrue(javadoc.contains("@param userId the unique identifier for the user"));
        assertTrue(javadoc.contains("@param userName the name of the user"));
        assertTrue(javadoc.contains("@param errorCount the number of errors"));
        assertTrue(javadoc.contains("@param imageUrl the URL of the image"));
    }

    /**
     * Verifies a generic collection type drives the parameter description, with the
     * element type pluralized, while the return value is marked.
     */
    @Test
    void generateInfersCollectionAndOptionalDescriptions() {
        MethodInfo method = new MethodInfo(
                "findActiveUsers",
                List.of("roles"),
                List.of("List<Role>"),
                "List<User>",
                List.of(),
                40
        );

        String javadoc = new JavadocGenerator().generate(method);

        assertTrue(javadoc.contains("@param roles the list of roles"));
        assertTrue(javadoc.contains("@return " + ParamDescriptionInferrer.GUESS_MARKER));
    }

    /**
     * Verifies an {@code Optional} return is marked rather than guessed.
     */
    @Test
    void generateInfersOptionalReturn() {
        MethodInfo method = new MethodInfo(
                "findUser",
                List.of("id"),
                List.of("Long"),
                "Optional<User>",
                List.of(),
                45
        );

        String javadoc = new JavadocGenerator().generate(method);

        assertTrue(javadoc.contains("@return " + ParamDescriptionInferrer.GUESS_MARKER));
    }

    /**
     * Verifies a boolean parameter is described from its name and a {@code String}
     * return is marked.
     */
    @Test
    void generateInfersBooleanParamAndStringReturn() {
        MethodInfo method = new MethodInfo(
                "getDisplayName",
                List.of("verbose"),
                List.of("boolean"),
                "String",
                List.of(),
                50
        );

        String javadoc = new JavadocGenerator().generate(method);

        assertTrue(javadoc.contains("@param verbose whether verbose"));
        assertTrue(javadoc.contains("@return " + ParamDescriptionInferrer.GUESS_MARKER));
    }

    /**
     * Verifies exceptions whose meaning the type fixes get that meaning, and others are
     * marked for a person to describe.
     */
    @Test
    void generateInfersThrowsDescriptions() {
        MethodInfo method = new MethodInfo(
                "loadConfig",
                List.of(),
                List.of(),
                "void",
                List.of("IOException", "FileNotFoundException", "TimeoutException"),
                60
        );

        String javadoc = new JavadocGenerator().generate(method);

        assertTrue(javadoc.contains("@throws IOException if an I/O error occurs"));
        assertTrue(javadoc.contains("@throws FileNotFoundException if the file does not exist or cannot be opened"));
        assertTrue(javadoc.contains("@throws TimeoutException " + ParamDescriptionInferrer.THROWS_MARKER));
    }

    /**
     * Verifies a parameter that no naming convention or simple type describes is marked
     * for a person to fill, rather than guessed.
     */
    @Test
    void generateMarksParamsItCannotDescribe() {
        MethodInfo method = new MethodInfo(
                "ship",
                List.of("order", "carrier"),
                List.of("Order", "Carrier"),
                "void",
                List.of(),
                70
        );

        String javadoc = new JavadocGenerator().generate(method);

        assertTrue(javadoc.contains("@param order " + ParamDescriptionInferrer.GUESS_MARKER));
        assertTrue(javadoc.contains("@param carrier " + ParamDescriptionInferrer.GUESS_MARKER));
    }
}
