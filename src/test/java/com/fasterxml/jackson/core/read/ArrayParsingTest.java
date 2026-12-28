package com.fasterxml.jackson.core.read;

import com.fasterxml.jackson.core.*;
import com.fasterxml.jackson.core.exc.StreamConstraintsException;
import com.fasterxml.jackson.core.json.JsonReadFeature;

/**
 * Set of additional unit for verifying array parsing, specifically
 * edge cases.
 */
public class ArrayParsingTest
    extends com.fasterxml.jackson.core.BaseTest
{
    public void testValidEmpty() throws Exception
    {
        final String DOC = "[   \n  ]";

        JsonParser jp = createParserUsingStream(DOC, "UTF-8");
        assertToken(JsonToken.START_ARRAY, jp.nextToken());
        assertToken(JsonToken.END_ARRAY, jp.nextToken());
        assertNull(jp.nextToken());
        jp.close();
    }

    public void testInvalidEmptyMissingClose() throws Exception
    {
        final String DOC = "[ ";

        JsonParser jp = createParserUsingStream(DOC, "UTF-8");
        assertToken(JsonToken.START_ARRAY, jp.nextToken());

        try {
            jp.nextToken();
            fail("Expected a parsing error for missing array close marker");
        } catch (JsonParseException jex) {
            verifyException(jex, "expected close marker for ARRAY");
        }
        jp.close();
    }

    public void testInvalidMissingFieldName() throws Exception
    {
        final String DOC = "[  : 3 ] ";

        JsonParser jp = createParserUsingStream(DOC, "UTF-8");
        assertToken(JsonToken.START_ARRAY, jp.nextToken());

        try {
            jp.nextToken();
            fail("Expected a parsing error for odd character");
        } catch (JsonParseException jex) {
            verifyException(jex, "Unexpected character");
        }
        jp.close();
    }

    public void testInvalidExtraComma() throws Exception
    {
        final String DOC = "[ 24, ] ";

        JsonParser jp = createParserUsingStream(DOC, "UTF-8");
        assertToken(JsonToken.START_ARRAY, jp.nextToken());
        assertToken(JsonToken.VALUE_NUMBER_INT, jp.nextToken());
        assertEquals(24, jp.getIntValue());

        try {
            jp.nextToken();
            fail("Expected a parsing error for missing array close marker");
        } catch (JsonParseException jex) {
            verifyException(jex, "expected a value");
        }
        jp.close();
    }
    
    /**
     * Tests the missing value as 'null' in an array 
     * This needs enabling of the Feature.ALLOW_MISSING_VALUES in JsonParser
     * This tests both Stream based parsing and the Reader based parsing
     * @throws Exception
     */
    public void testMissingValueAsNullByEnablingFeature() throws Exception
    {
    	_testMissingValueByEnablingFeature(true);
    	_testMissingValueByEnablingFeature(false);
    }

    /**
     * Tests the missing value in an array by not enabling 
     * the Feature.ALLOW_MISSING_VALUES
     * @throws Exception
     */
    public void testMissingValueAsNullByNotEnablingFeature() throws Exception
    {
    	_testMissingValueNotEnablingFeature(true);
    	_testMissingValueNotEnablingFeature(false);
    }
    
    /**
     * Tests the not missing any value in an array by enabling the 
     * Feature.ALLOW_MISSING_VALUES in JsonParser
     * This tests both Stream based parsing and the Reader based parsing for not missing any value
     * @throws Exception
     */
    public void testNotMissingValueByEnablingFeature() throws Exception
    {
        _testNotMissingValueByEnablingFeature(true);
        _testNotMissingValueByEnablingFeature(false);
    }

    public void testDeepNesting() throws Exception
    {
        final String DOC = createDeepNestedDoc(1050);
        try (JsonParser jp = createParserUsingStream(new JsonFactory(), DOC, "UTF-8")) {
            JsonToken jt;
            while ((jt = jp.nextToken()) != null) {

            }
            fail("expected StreamConstraintsException");
        } catch (StreamConstraintsException e) {
            assertEquals("Depth (1001) exceeds the maximum allowed nesting depth (1000)", e.getMessage());
        }
    }

    // [core#943]: verify nesting depth is enforced by every parser backend,
    // not just the byte-based streaming one
    public void testDeepNestingAllBackends() throws Exception
    {
        final String DOC = createDeepNestedDoc(1050);
        for (int mode : ALL_MODES) {
            JsonParser p = createParser(newStreamFactory(), mode, DOC);
            try {
                while (p.nextToken() != null) { }
                fail("expected StreamConstraintsException for mode "+mode);
            } catch (StreamConstraintsException e) {
                verifyException(e, "Depth (1001) exceeds the maximum allowed nesting depth (1000)");
            }
            p.close();
        }
    }

    // Verify the limit does not trigger for documents that stay at (or below)
    // the maximum allowed depth: no false positives
    public void testNestingDepthAtMaximum() throws Exception
    {
        final String DOC = createNestedArrayDoc(StreamReadConstraints.DEFAULT_MAX_DEPTH);
        for (int mode : ALL_MODES) {
            JsonParser p = createParser(newStreamFactory(), mode, DOC);
            int arrays = 0;
            JsonToken t;
            while ((t = p.nextToken()) != null) {
                if (t == JsonToken.START_ARRAY) {
                    ++arrays;
                }
            }
            assertEquals(StreamReadConstraints.DEFAULT_MAX_DEPTH, arrays);
            p.close();
        }

        // and one deeper than the maximum must fail
        final String TOO_DEEP = createNestedArrayDoc(StreamReadConstraints.DEFAULT_MAX_DEPTH + 1);
        for (int mode : ALL_MODES) {
            JsonParser p = createParser(newStreamFactory(), mode, TOO_DEEP);
            try {
                while (p.nextToken() != null) { }
                fail("expected StreamConstraintsException for mode "+mode);
            } catch (StreamConstraintsException e) {
                verifyException(e, "Depth (1001) exceeds the maximum allowed nesting depth (1000)");
            }
            p.close();
        }
    }

    // Verify the limit is configurable via `StreamReadConstraints`
    public void testCustomMaxNestingDepth() throws Exception
    {
        final JsonFactory f = new JsonFactoryBuilder()
                .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(10).build())
                .build();

        // exactly at the custom limit: fine
        for (int mode : ALL_MODES) {
            JsonParser p = createParser(f, mode, createNestedArrayDoc(10));
            while (p.nextToken() != null) { }
            p.close();
        }

        // one past it: fails
        for (int mode : ALL_MODES) {
            JsonParser p = createParser(f, mode, createNestedArrayDoc(11));
            try {
                while (p.nextToken() != null) { }
                fail("expected StreamConstraintsException for mode "+mode);
            } catch (StreamConstraintsException e) {
                verifyException(e, "Depth (11) exceeds the maximum allowed nesting depth (10)");
            }
            p.close();
        }

        // ... and a document that would fail with the default limit passes when
        // constraints are relaxed
        final JsonFactory unlimited = new JsonFactoryBuilder()
                .streamReadConstraints(StreamReadConstraints.builder()
                        .maxNestingDepth(Integer.MAX_VALUE).build())
                .build();
        JsonParser p = createParser(unlimited, MODE_INPUT_STREAM, createDeepNestedDoc(1050));
        while (p.nextToken() != null) { }
        p.close();
    }

    private void _testMissingValueByEnablingFeature(boolean useStream) throws Exception {
        String DOC = "[ \"a\",,,,\"abc\", ] ";

        JsonFactory f = JsonFactory.builder()
                .enable(JsonReadFeature.ALLOW_MISSING_VALUES)
                .build();
        JsonParser jp = useStream ? createParserUsingStream(f, DOC, "UTF-8")
   			          : createParserUsingReader(f, DOC);
        
        assertToken(JsonToken.START_ARRAY, jp.nextToken());
        assertToken(JsonToken.VALUE_STRING, jp.nextToken());
        assertEquals("a", jp.getValueAsString());
        
        assertToken(JsonToken.VALUE_NULL, jp.nextToken());
        assertToken(JsonToken.VALUE_NULL, jp.nextToken());
        assertToken(JsonToken.VALUE_NULL, jp.nextToken());
        assertToken(JsonToken.VALUE_STRING, jp.nextToken());
        assertToken(JsonToken.VALUE_NULL, jp.nextToken());
        assertToken(JsonToken.END_ARRAY, jp.nextToken());
        assertNull(jp.nextToken());
             
        jp.close();

        // And another take
        DOC = "[,] ";
        jp = useStream ? createParserUsingStream(f, DOC, "UTF-8")
                : createParserUsingReader(f, DOC);

        assertToken(JsonToken.START_ARRAY, jp.nextToken());
        assertToken(JsonToken.VALUE_NULL, jp.nextToken());
        assertToken(JsonToken.VALUE_NULL, jp.nextToken());
        assertToken(JsonToken.END_ARRAY, jp.nextToken());
        assertNull(jp.nextToken());

        jp.close();
    }
    
    private void _testMissingValueNotEnablingFeature(boolean useStream) throws Exception {
    	final String DOC = "[ \"a\",,\"abc\"] ";

    	JsonFactory f = new JsonFactory();
    	
        JsonParser jp = useStream ? createParserUsingStream(f, DOC, "UTF-8")
   			          : createParserUsingReader(f, DOC);
        
        assertToken(JsonToken.START_ARRAY, jp.nextToken());
        assertToken(JsonToken.VALUE_STRING, jp.nextToken());
        assertEquals("a", jp.getValueAsString());
        try {
	        assertToken(JsonToken.VALUE_STRING, jp.nextToken());
	        fail("Expecting exception here");
        }
        catch(JsonParseException ex){
        	verifyException(ex, "expected a valid value", "expected a value");
        }
        jp.close();
    }
    
    private void _testNotMissingValueByEnablingFeature(boolean useStream) throws Exception {
        final String DOC = "[ \"a\",\"abc\"] ";

        JsonFactory f = JsonFactory.builder()
                .enable(JsonReadFeature.ALLOW_MISSING_VALUES)
                .build();
        JsonParser jp = useStream ? createParserUsingStream(f, DOC, "UTF-8")
   			          : createParserUsingReader(f, DOC);
        
        assertToken(JsonToken.START_ARRAY, jp.nextToken());
        assertToken(JsonToken.VALUE_STRING, jp.nextToken());
        assertEquals("a", jp.getValueAsString());
        
        assertToken(JsonToken.VALUE_STRING, jp.nextToken());
        assertToken(JsonToken.END_ARRAY, jp.nextToken());
             
        jp.close();
    }

    private String createDeepNestedDoc(final int depth) {
        StringBuilder sb = new StringBuilder();
        sb.append("[");
        for (int i = 0; i < depth; i++) {
            sb.append("{ \"a\": [");
        }
        sb.append(" \"val\" ");
        for (int i = 0; i < depth; i++) {
            sb.append("]}");
        }
        sb.append("]");
        return sb.toString();
    }

    // Produces a document whose maximum nesting depth is exactly `depth`
    private String createNestedArrayDoc(final int depth) {
        StringBuilder sb = new StringBuilder(2 * depth + 8);
        for (int i = 0; i < depth; i++) {
            sb.append('[');
        }
        sb.append(" 42 ");
        for (int i = 0; i < depth; i++) {
            sb.append(']');
        }
        return sb.toString();
    }
}
