package com.amosquety.javacodecommenter.parser;

import com.amosquety.javacodecommenter.model.MethodInfo;
import com.amosquety.javacodecommenter.model.ThrowFact;
import com.amosquety.javacodecommenter.model.TypeInfo;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests what the parser reads from source: declarations and the facts their code states.
 */
class JavaSourceParserTest {

    /**
     * Parses source held in memory.
     *
     * @param source the Java source
     * @return the parser
     * @throws IOException if the source does not parse
     */
    private JavaSourceParser parse(String source) throws IOException {
        return new JavaSourceParser(null, source);
    }

    /**
     * Every kind of type is found, and record components become parameters.
     */
    @Test
    void extractsAllTypeKinds() throws IOException {
        List<TypeInfo> types = parse("""
                class C {}
                interface I {}
                enum E { A }
                record R(String sku, int quantity) {}
                @interface Marker {}
                sealed interface S permits T {}
                final class T implements S {}
                """).extractTypes();

        assertEquals(List.of(TypeInfo.Kind.CLASS, TypeInfo.Kind.INTERFACE, TypeInfo.Kind.ENUM, TypeInfo.Kind.RECORD,
                        TypeInfo.Kind.ANNOTATION, TypeInfo.Kind.INTERFACE, TypeInfo.Kind.CLASS),
                types.stream().map(TypeInfo::getKind).toList());
        assertEquals(List.of("sku", "quantity"), types.get(3).getComponentNames());
    }

    /**
     * Local classes are not documented by the javadoc tool, so they are left out.
     */
    @Test
    void skipsLocalClasses() throws IOException {
        List<TypeInfo> types = parse("""
                class Outer {
                    void run() {
                        class Helper {}
                        record Pair(int a, int b) {}
                    }
                }
                """).extractTypes();
        assertEquals(List.of("Outer"), types.stream().map(TypeInfo::getName).toList());
    }

    /**
     * Constructors are extracted alongside methods, and {@code @Override} is noticed.
     */
    @Test
    void extractsConstructorsAndOverrides() throws IOException {
        List<MethodInfo> methods = parse("""
                class A {
                    A(int size) {}
                    @Override public String toString() { return ""; }
                }
                """).extractMethods();

        assertEquals(MethodInfo.Kind.CONSTRUCTOR, methods.get(0).getKind());
        assertEquals(List.of("size"), methods.get(0).getParamNames());
        assertTrue(methods.get(1).isOverride());
        assertTrue(methods.get(1).inheritsDocumentation());
    }

    /**
     * A throw guarded by an {@code if} records the condition; other throws record none.
     */
    @Test
    void readsThrowConditions() throws IOException {
        MethodInfo method = parse("""
                class A {
                    void check(String id, int n) {
                        if (id == null) {
                            throw new IllegalArgumentException("id");
                        }
                        if (n < 0) throw new IllegalStateException();
                        for (int i = 0; i < n; i++) { throw new UnsupportedOperationException(); }
                    }
                }
                """).extractMethods().get(0);

        List<ThrowFact> facts = method.getBodyThrows();
        assertEquals(3, facts.size());
        assertEquals("{@code id == null}", facts.get(0).condition());
        assertEquals("{@code n < 0}", facts.get(1).condition());
        assertTrue(facts.get(2).getCondition().isEmpty());
    }

    /**
     * Throws that cannot leave the method (caught, in a lambda, in an anonymous class)
     * are not recorded.
     */
    @Test
    void ignoresThrowsThatDoNotLeaveTheMethod() throws IOException {
        MethodInfo method = parse("""
                class A {
                    void run() {
                        try { throw new IllegalStateException(); } catch (IllegalStateException e) { }
                        Runnable r = () -> { throw new UnsupportedOperationException(); };
                        Object o = new Object() { void f() { throw new IllegalArgumentException(); } };
                    }
                }
                """).extractMethods().get(0);

        assertTrue(method.getBodyThrows().isEmpty());
    }

    /**
     * A boolean method whose body is one {@code return} records the returned expression.
     */
    @Test
    void readsBooleanReturnExpression() throws IOException {
        List<MethodInfo> methods = parse("""
                class A {
                    boolean isOverdue(long due, long today) { return today > due; }
                    boolean alwaysTrue() { return true; }
                }
                """).extractMethods();

        assertEquals("today > due", methods.get(0).getBooleanReturnExpression().orElseThrow());
        assertTrue(methods.get(1).getBooleanReturnExpression().isEmpty());
    }

    /**
     * A plain comment directly above becomes the summary; code-like comments do not.
     */
    @Test
    void readsCommentSummaries() throws IOException {
        List<MethodInfo> methods = parse("""
                class A {
                    // work out the total
                    // after any discount
                    double total() { return 0; }

                    // int old = 1;
                    void legacy() {}

                    // TODO remove this
                    void stale() {}

                    // // nested slashes
                    void nested() {}

                    // ---------------
                    void ruler() {}
                }
                """).extractMethods();

        assertEquals("Work out the total after any discount.", methods.get(0).getCommentSummary().orElseThrow());
        assertFalse(methods.get(1).getCommentSummary().isPresent());
        assertFalse(methods.get(2).getCommentSummary().isPresent());
        assertEquals("Nested slashes.", methods.get(3).getCommentSummary().orElseThrow());
        assertFalse(methods.get(4).getCommentSummary().isPresent());
    }

    /**
     * Existing Javadoc and its position are recorded.
     */
    @Test
    void recordsJavadocAndPositions() throws IOException {
        MethodInfo method = parse("""
                class A {
                    /** Runs it. */
                    void run() {}
                }
                """).extractMethods().get(0);

        assertTrue(method.hasExistingJavadoc());
        assertEquals(2, method.getJavadocSpan().orElseThrow().beginLine());
        assertEquals(3, method.getDeclarationSpan().orElseThrow().beginLine());
    }

    /**
     * Source that does not parse is reported as an {@link IOException}.
     */
    @Test
    void unparseableSourceIsAnIoException() {
        assertThrows(IOException.class, () -> parse("class {"));
    }
}
