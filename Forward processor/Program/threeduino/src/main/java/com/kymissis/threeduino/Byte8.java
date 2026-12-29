package com.kymissis.threeduino;

import com.dauphine.ccm.Utils;

public final class Byte8 {
byte[] bytes;
public Byte8(byte[] bytes){
this.bytes = bytes;
}

public Byte8(String bytes){
this.bytes = Utils.hexadecimalStringToByteArray(bytes);
}

}

