package com.kymissis.threeduino;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

/**
 * Unit test for simple App.
 */
public class AppTest 
    extends TestCase
{
    /**
     * Create the test case
     *
     * @param testName name of the test case
     */
    public AppTest( String testName )
    {
        super( testName );
    }

    /**
     * @return the suite of tests being tested
     */
    public static Test suite()
    {
        return new TestSuite( AppTest.class );
    }

    /**
     * Rigourous Test :-)
     */
    public void testApp()
    {
        assertTrue( true );
    }

    public void testRomAddress4000Layout()
    {
        assertEquals("00000000004000", CartridgeCli.romAddress(0x4000));
        assertEquals("00000000000200", CartridgeCli.romAddress(0x200));
    }

    public void testNcsdImageSizeComesFromRomHeader()
    {
        byte[] header = new byte[512];
        header[0x100] = 'N';
        header[0x101] = 'C';
        header[0x102] = 'S';
        header[0x103] = 'D';
        header[0x106] = 0x20;

        assertEquals(1024L * 1024 * 1024, CartridgeCli.ncsdImageSizeBytes(header));
    }

    public void testNcsdFirstPartitionOffset()
    {
        byte[] header = new byte[512];
        header[0x100] = 'N';
        header[0x101] = 'C';
        header[0x102] = 'S';
        header[0x103] = 'D';
        header[0x120] = 0x20;

        assertEquals(0x4000L, CartridgeCli.ncsdFirstPartitionOffsetBytes(header));
    }

    public void testNcsdImageSizeRejectsInitialDataHeader()
    {
        byte[] initialData = new byte[512];
        initialData[0x100] = 'N';
        initialData[0x101] = 'C';
        initialData[0x102] = 'C';
        initialData[0x103] = 'H';

        try {
            CartridgeCli.ncsdImageSizeBytes(initialData);
            fail("Expected non-NCSD input to be rejected");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("NCSD"));
        }
    }

    public void testGamecardCrc32KnownVector()
    {
        byte[] data = "123456789".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        assertEquals(0xCBF43926L, GamecardCrc32.calculate(data));
    }

    public void testGamecardCrc32DetectsOnlyAllZeroWireTrailer()
    {
        assertTrue(GamecardCrc32.isZeroTrailer(new byte[4]));
        assertFalse(GamecardCrc32.isZeroTrailer(new byte[]{0, 0, 0, 1}));
    }

    public void testGamecardCrc32AcceptsBothTrailerByteOrders()
    {
        byte[] data = "123456789".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        GamecardCrc32.verify(data, new byte[]{(byte) 0xCB, (byte) 0xF4, 0x39, 0x26});
        GamecardCrc32.verify(data, new byte[]{0x26, 0x39, (byte) 0xF4, (byte) 0xCB});
    }

    public void testGamecardCrc32RejectsCorruptTrailer()
    {
        byte[] data = "123456789".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        try {
            GamecardCrc32.verify(data, new byte[]{0x26, 0x39, (byte) 0xF4, (byte) 0xCA});
            fail("Expected corrupt gamecard CRC to be rejected");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("CRC mismatch"));
        }
    }

    public void testResumeDiscardsIncompleteTrailingBlock() throws Exception
    {
        byte[] romHeader = new byte[512];
        java.nio.file.Path output = java.nio.file.Files.createTempFile(
                "threeduino-resume-test", ".3ds");
        try {
            byte[] partialBlock = new byte[513];
            partialBlock[512] = 1;
            java.nio.file.Files.write(output, partialBlock);
            RomHandshake.Result handshake =
                    new RomHandshake.Result(new byte[512], new byte[4], romHeader, null);

            CartridgeCli.ResumeState state = CartridgeCli.prepareResume(
                    null, output, true, handshake, 1024, 512);

            assertEquals(512L, state.offset());
            assertEquals(1L, state.discardedBytes());
            assertEquals(512L, java.nio.file.Files.size(output));
        } finally {
            java.nio.file.Files.deleteIfExists(output);
        }
    }

    public void testSmdhTitleAndIconBecomeAvailableIndependently()
    {
        java.util.concurrent.atomic.AtomicReference<String> name =
                new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.atomic.AtomicReference<String> publisher =
                new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.atomic.AtomicReference<java.awt.image.BufferedImage> icon =
                new java.util.concurrent.atomic.AtomicReference<>();
        CartridgeDownloaderApp.SmdhMetadataScanner scanner =
                new CartridgeDownloaderApp.SmdhMetadataScanner(
                        name::set, publisher::set, icon::set);

        byte[] smdh = new byte[0x2E40];
        smdh[0] = 'S';
        smdh[1] = 'M';
        smdh[2] = 'D';
        smdh[3] = 'H';
        byte[] title = "Full Game Title".getBytes(java.nio.charset.StandardCharsets.UTF_16LE);
        System.arraycopy(title, 0, smdh, 0x208, title.length);
        byte[] company = "Publisher".getBytes(java.nio.charset.StandardCharsets.UTF_16LE);
        System.arraycopy(company, 0, smdh, 0x388, company.length);
        smdh[0x1C41] = (byte) 0xF8;

        scanner.accept(new byte[]{'x', 'S', 'M'}, 3);
        byte[] titleBytes = java.util.Arrays.copyOfRange(smdh, 2, 0x288);
        scanner.accept(titleBytes, titleBytes.length);
        assertEquals("Full Game Title", name.get());
        assertNull(icon.get());
        assertFalse(scanner.iconReady());

        byte[] remainingBytes = java.util.Arrays.copyOfRange(smdh, 0x288, smdh.length);
        scanner.accept(remainingBytes, remainingBytes.length);
        assertEquals("Publisher", publisher.get());
        assertNotNull(icon.get());
        assertEquals(0xFFFF0000, icon.get().getRGB(0, 0));
        assertTrue(scanner.found());
        assertTrue(scanner.nameReady());
        assertTrue(scanner.iconReady());
    }
}
