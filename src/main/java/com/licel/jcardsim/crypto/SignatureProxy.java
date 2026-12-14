/*
 * Copyright 2015-present Licel Corporation.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.licel.jcardsim.crypto;

import javacard.security.CryptoException;
import javacard.security.Signature;

/**
 * ProxyClass for <code>Signature</code>
 * @see Signature
 */
public class SignatureProxy {
    // The Preview cipher identifier is absent from the Java Card 3.0.5 API.
    static final byte PREVIEW_SIG_CIPHER_ML_DSA = 0x15;
    static final byte PREVIEW_SIG_CIPHER_ML_DSA_EXTERNAL_MU = 0x16;
    static final byte PREVIEW_SIG_CIPHER_ML_DSA_EXPAND_SEED = 0x17;
    static final byte PREVIEW_SIG_CIPHER_ML_DSA_EXTERNAL_MU_EXPAND_SEED = 0x18;

    /**
     * Creates a <code>Signature</code> object instance of the selected algorithm.
     * @param algorithm the desired Signature algorithm. Valid codes listed in
     * ALG_ .. constants above e.g. <A HREF="../../javacard/security/Signature.html#ALG_DES_MAC4_NOPAD"><CODE>ALG_DES_MAC4_NOPAD</CODE></A>
     * @param externalAccess <code>true</code> indicates that the instance will be shared among
     * multiple applet instances and that the <code>Signature</code> instance will also be accessed (via a <code>Shareable</code>
     * interface) when the owner of the <code>Signature</code> instance is not the currently selected applet.
     * If <code>true</code> the implementation must not allocate CLEAR_ON_DESELECT transient space for internal data.
     * @return the <code>Signature</code> object instance of the requested algorithm
     * @throws CryptoException with the following reason codes:<ul>
     * <li><code>CryptoException.NO_SUCH_ALGORITHM</code> if the requested algorithm
     * or shared access mode is not supported.</ul>
     */
    public static final Signature getInstance(byte algorithm, boolean externalAccess)
            throws CryptoException {
        Signature instance = null;
        //TODO: implement externalAccess logic
//        if (externalAccess) {
//            CryptoException.throwIt(CryptoException.NO_SUCH_ALGORITHM);
//        }
        switch (algorithm) {
            case Signature.ALG_RSA_SHA_ISO9796:
            case Signature.ALG_RSA_SHA_PKCS1:
            case Signature.ALG_RSA_SHA_224_PKCS1:
            case Signature.ALG_RSA_SHA_256_PKCS1:
            case Signature.ALG_RSA_SHA_384_PKCS1:
            case Signature.ALG_RSA_SHA_512_PKCS1:
            case Signature.ALG_RSA_SHA_PKCS1_PSS:
            case Signature.ALG_RSA_SHA_224_PKCS1_PSS:
            case Signature.ALG_RSA_SHA_256_PKCS1_PSS:
            case Signature.ALG_RSA_SHA_384_PKCS1_PSS:
            case Signature.ALG_RSA_SHA_512_PKCS1_PSS:
            case Signature.ALG_RSA_MD5_PKCS1:
            case Signature.ALG_RSA_RIPEMD160_ISO9796:
            case Signature.ALG_RSA_RIPEMD160_PKCS1:
            case Signature.ALG_ECDSA_SHA:
            case Signature.ALG_ECDSA_SHA_224:
            case Signature.ALG_ECDSA_SHA_256:
            case Signature.ALG_ECDSA_SHA_384:
            case Signature.ALG_ECDSA_SHA_512:
            case Signature.ALG_RSA_SHA_ISO9796_MR:
            case Signature.ALG_DSA_SHA:
            case Signature.ALG_RSA_SHA_RFC2409:
            case Signature.ALG_RSA_MD5_RFC2409:
            case Signature.ALG_RSA_MD5_PKCS1_PSS:
            case Signature.ALG_RSA_RIPEMD160_PKCS1_PSS:
            case Signature.ALG_RSA_RIPEMD160_ISO9796_MR:
                System.out.println("getInstance of assymetric algo: " + algorithm);
                try {
                    instance = new AsymmetricSignatureImpl(algorithm);
                    System.out.println("getInstance of assymetric algo: " + algorithm + " is OK!");
                } catch(Exception e) {
                    e.printStackTrace();
                    e.getCause().printStackTrace();
                    CryptoException.throwIt(CryptoException.INVALID_INIT);
                }
                break;

            case Signature.ALG_DES_MAC4_NOPAD:
            case Signature.ALG_DES_MAC8_NOPAD:
            case Signature.ALG_DES_MAC4_ISO9797_M1:
            case Signature.ALG_DES_MAC8_ISO9797_M1:
            case Signature.ALG_DES_MAC4_ISO9797_M2:
            case Signature.ALG_DES_MAC8_ISO9797_M2:
            case Signature.ALG_DES_MAC8_ISO9797_1_M2_ALG3:
            case Signature.ALG_DES_MAC4_PKCS5:
            case Signature.ALG_DES_MAC8_PKCS5:
            case Signature.ALG_AES_MAC_128_NOPAD:
            case Signature.ALG_HMAC_SHA1:                
            case Signature.ALG_HMAC_SHA_256:                
            case Signature.ALG_HMAC_SHA_384:                
            case Signature.ALG_HMAC_SHA_512:                
            case Signature.ALG_HMAC_MD5:                
            case Signature.ALG_HMAC_RIPEMD160:
            case Signature.ALG_AES_CMAC_128:
                instance = new SymmetricSignatureImpl(algorithm);
                break;

            default:
                CryptoException.throwIt(CryptoException.NO_SUCH_ALGORITHM);
                break;


        }
        return instance;
    }

    public static final Signature getInstance(byte messageDigestAlgorithm, byte cipherAlgorithm,
                                              byte paddingAlgorithm, boolean externalAccess) throws CryptoException {
        Signature instance = null;

        switch(cipherAlgorithm){
            case Signature.SIG_CIPHER_DES_MAC4:
            case Signature.SIG_CIPHER_DES_MAC8:
            case Signature.SIG_CIPHER_AES_MAC128:
            case Signature.SIG_CIPHER_HMAC:
            case Signature.SIG_CIPHER_KOREAN_SEED_MAC:
            case Signature.SIG_CIPHER_AES_CMAC128:
                instance = new SymmetricSignatureImpl(messageDigestAlgorithm, cipherAlgorithm, paddingAlgorithm);
                break;

            case Signature.SIG_CIPHER_RSA:
            case Signature.SIG_CIPHER_DSA:
            case Signature.SIG_CIPHER_ECDSA:
            case Signature.SIG_CIPHER_ECDSA_PLAIN:
            case PREVIEW_SIG_CIPHER_ML_DSA:
            case PREVIEW_SIG_CIPHER_ML_DSA_EXTERNAL_MU:
            case PREVIEW_SIG_CIPHER_ML_DSA_EXPAND_SEED:
            case PREVIEW_SIG_CIPHER_ML_DSA_EXTERNAL_MU_EXPAND_SEED:
                instance = new AsymmetricSignatureImpl(messageDigestAlgorithm, cipherAlgorithm, paddingAlgorithm);
                break;

            default:
                CryptoException.throwIt(CryptoException.NO_SUCH_ALGORITHM);
                break;
        }
        return instance;
    }

}
