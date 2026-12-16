/*
 * Copyright 2011-present Licel LLC.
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

import java.lang.reflect.Field;
import java.security.SecureRandom;
import javacard.framework.JCSystem;
import javacard.framework.Util;
import javacard.security.CryptoException;
import javacard.security.Key;
import javacard.security.Signature;
import javacard.security.SignatureMessageRecovery;
import javacard.security.MessageDigest;
import javacardx.crypto.Cipher;

import org.bouncycastle.crypto.CipherParameters;
import org.bouncycastle.crypto.DataLengthException;
import org.bouncycastle.crypto.Digest;
import org.bouncycastle.crypto.Signer;
import org.bouncycastle.crypto.SignerWithRecovery;
import org.bouncycastle.crypto.digests.MD5Digest;
import org.bouncycastle.crypto.digests.NullDigest;
import org.bouncycastle.crypto.digests.RIPEMD160Digest;
import org.bouncycastle.crypto.digests.SHA1Digest;
import org.bouncycastle.crypto.digests.SHA224Digest;
import org.bouncycastle.crypto.digests.SHA256Digest;
import org.bouncycastle.crypto.digests.SHA384Digest;
import org.bouncycastle.crypto.digests.SHA512Digest;
import org.bouncycastle.crypto.engines.RSAEngine;
import org.bouncycastle.crypto.params.ParametersWithContext;
import org.bouncycastle.crypto.params.ParametersWithRandom;
import org.bouncycastle.crypto.signers.*;

/*
 * Implementation <code>Signature</code> with asymmetric keys based
 * on BouncyCastle CryptoAPI.
 * @see Signature
 */
public class AsymmetricSignatureImpl extends Signature implements SignatureMessageRecovery{
    private final static byte UNDEFINED_SIG_ALG = 0;
    private static final short ML_DSA_MU_LENGTH = 64;

    Signer engine;
    Key key;
    byte algorithm;
    byte messageDigestAlgorithm = MessageDigest.ALG_NULL;
    byte cipherAlgorithm;
    byte paddingAlgorithm;
    boolean isInitialized;
    boolean isRecovery;
    byte[] preSig;

    Digest digest;
    boolean isImplicitTrailer;

    public AsymmetricSignatureImpl(byte algorithm) {
        this.algorithm = algorithm;
        this.messageDigestAlgorithm = getMessageDigestAlgorithm();
        this.cipherAlgorithm = getCipherAlgorithm();

        switch (algorithm) {
            case ALG_RSA_SHA_ISO9796:
                digest = new SHA1Digest();
                engine = new ISO9796d2Signer(new RSAEngine(), digest);
                break;
            case ALG_RSA_SHA_ISO9796_MR:
                // Generate a signer with implicit trailers for ISO9796-2.
                digest = new SHA1Digest();
                engine = new ISO9796d2Signer(new RSAEngine(), digest, true);
                isImplicitTrailer = true;
                isRecovery = true;
                break;
            case ALG_RSA_SHA_PKCS1:
                digest = new SHA1Digest();
                engine = new RSADigestSigner(new BouncyCastlePrecomputedOrDigestProxy(digest));
                break;
            case ALG_RSA_SHA_224_PKCS1:
                digest = new SHA224Digest();
                engine = new RSADigestSigner(new BouncyCastlePrecomputedOrDigestProxy(digest));
                break;
            case ALG_RSA_SHA_256_PKCS1:
                digest = new SHA256Digest();
                engine = new RSADigestSigner(new BouncyCastlePrecomputedOrDigestProxy(digest));
                break;
            case ALG_RSA_SHA_384_PKCS1:
                digest = new SHA384Digest();
                engine = new RSADigestSigner(new BouncyCastlePrecomputedOrDigestProxy(digest));
                break;
            case ALG_RSA_SHA_512_PKCS1:
                digest = new SHA512Digest();
                engine = new RSADigestSigner(new BouncyCastlePrecomputedOrDigestProxy(digest));
                break;
            case ALG_RSA_SHA_PKCS1_PSS:
                digest = new SHA1Digest();
                engine = new PSSSigner(new RSAEngine(), new BouncyCastlePrecomputedOrDigestProxy(digest), digest.getDigestSize());
                break;
            case ALG_RSA_SHA_224_PKCS1_PSS:
                digest = new SHA224Digest();
                engine = new PSSSigner(new RSAEngine(), new BouncyCastlePrecomputedOrDigestProxy(digest), digest.getDigestSize());
                break;
            case ALG_RSA_SHA_256_PKCS1_PSS:
                digest = new SHA256Digest();
                engine = new PSSSigner(new RSAEngine(), new BouncyCastlePrecomputedOrDigestProxy(digest), digest.getDigestSize());
                break;
            case ALG_RSA_SHA_384_PKCS1_PSS:
                digest = new SHA384Digest();
                engine = new PSSSigner(new RSAEngine(), new BouncyCastlePrecomputedOrDigestProxy(digest), digest.getDigestSize());
                break;
            case ALG_RSA_SHA_512_PKCS1_PSS:
                digest = new SHA512Digest();
                engine = new PSSSigner(new RSAEngine(), new BouncyCastlePrecomputedOrDigestProxy(digest), digest.getDigestSize());
                break;
            case ALG_RSA_MD5_PKCS1:
                digest = new MD5Digest();
                engine = new RSADigestSigner(new BouncyCastlePrecomputedOrDigestProxy(digest));
                break;
            case ALG_RSA_RIPEMD160_ISO9796:
                digest = new RIPEMD160Digest();
                engine = new ISO9796d2Signer(new RSAEngine(), digest);
                break;
            case ALG_RSA_RIPEMD160_PKCS1:
                digest = new RIPEMD160Digest();
                engine = new RSADigestSigner(new BouncyCastlePrecomputedOrDigestProxy(digest));
                break;
            case ALG_ECDSA_SHA:
                digest = new SHA1Digest();
                engine = new DSADigestSigner(new ECDSASigner(), new BouncyCastlePrecomputedOrDigestProxy(digest));
                break;
            case ALG_ECDSA_SHA_224:
                digest = new SHA224Digest();
                engine = new DSADigestSigner(new ECDSASigner(), new BouncyCastlePrecomputedOrDigestProxy(digest));
                break;
            case ALG_ECDSA_SHA_256:
                digest = new SHA256Digest();
                engine = new DSADigestSigner(new ECDSASigner(), new BouncyCastlePrecomputedOrDigestProxy(digest));
                break;
            case ALG_ECDSA_SHA_384:
                digest = new SHA384Digest();
                engine = new DSADigestSigner(new ECDSASigner(), new BouncyCastlePrecomputedOrDigestProxy(digest));
                break;
            case ALG_ECDSA_SHA_512:
                digest = new SHA512Digest();
                engine = new DSADigestSigner(new ECDSASigner(), new BouncyCastlePrecomputedOrDigestProxy(digest));
                break;
            case ALG_DSA_SHA:
                digest = new SHA1Digest();
                engine = new DSADigestSigner(new DSASigner(), new BouncyCastlePrecomputedOrDigestProxy(digest));
                break;
            case ALG_RSA_MD5_PKCS1_PSS:
                digest = new MD5Digest();
                engine = new PSSSigner(new RSAEngine(), new BouncyCastlePrecomputedOrDigestProxy(digest), digest.getDigestSize());
                break;
            case ALG_RSA_RIPEMD160_PKCS1_PSS:
                digest = new RIPEMD160Digest();
                engine = new PSSSigner(new RSAEngine(), new BouncyCastlePrecomputedOrDigestProxy(digest), digest.getDigestSize());
                break;

            case ALG_RSA_SHA_RFC2409:
            case ALG_RSA_MD5_RFC2409:
            case ALG_RSA_RIPEMD160_ISO9796_MR:
                throw new UnsupportedOperationException();

            default:
                CryptoException.throwIt(CryptoException.NO_SUCH_ALGORITHM);
                break;
        }
    }

    public AsymmetricSignatureImpl(byte messageDigestAlgorithm, byte cipherAlgorithm, byte paddingAlgorithm) {
        this.algorithm = UNDEFINED_SIG_ALG;
        isImplicitTrailer = false;
        this.messageDigestAlgorithm = messageDigestAlgorithm;
        this.cipherAlgorithm = cipherAlgorithm;
        this.paddingAlgorithm = paddingAlgorithm;
        isRecovery = false;
        if (cipherAlgorithm == SignatureProxy.PREVIEW_SIG_CIPHER_ML_DSA
                || cipherAlgorithm == SignatureProxy.PREVIEW_SIG_CIPHER_ML_DSA_EXPAND_SEED
                || isExternalMu()) {
            if (messageDigestAlgorithm != MessageDigest.ALG_NULL || paddingAlgorithm != Cipher.PAD_NULL) {
                CryptoException.throwIt(CryptoException.NO_SUCH_ALGORITHM);
            }
            engine = isExternalMu() ? new MLDSAExternalMuSigner() : new MLDSAContextSigner();
            return;
        }
        if (isRawECDSAWithoutHash()) {
            engine = new DSADigestSigner(new ECDSASigner(), new BouncyCastlePrecomputedOrDigestProxy(new NullDigest()));
            return;
        }

        switch(this.messageDigestAlgorithm ){
            case MessageDigest.ALG_SHA:
                digest = new SHA1Digest();
                break;

            case MessageDigest.ALG_SHA_224:
                digest = new SHA224Digest();
                break;

            case MessageDigest.ALG_SHA_256:
                digest = new SHA256Digest();
                break;

            case MessageDigest.ALG_SHA_384:
                digest = new SHA384Digest();
                break;

            case MessageDigest.ALG_SHA_512:
                digest = new SHA512Digest();
                break;

            case MessageDigest.ALG_MD5:
                digest = new MD5Digest();
                break;

            case MessageDigest.ALG_RIPEMD160:
                digest = new RIPEMD160Digest();
                break;

            default:
                CryptoException.throwIt(CryptoException.NO_SUCH_ALGORITHM);
                break;
        }

        switch (this.cipherAlgorithm) {
            case Signature.SIG_CIPHER_RSA:{
                switch (this.paddingAlgorithm) {
                    case Cipher.PAD_ISO9796:
                        engine = new ISO9796d2Signer(new RSAEngine(), digest);
                        break;

                    case Cipher.PAD_ISO9796_MR:
                        engine = new ISO9796d2Signer(new RSAEngine(), digest, true);
                        isImplicitTrailer = true;
                        isRecovery = true;
                        break;

                    case Cipher.PAD_PKCS1:
                        engine = new RSADigestSigner(new BouncyCastlePrecomputedOrDigestProxy(digest));
                        break;

                    case Cipher.PAD_PKCS1_PSS:
                        engine = new PSSSigner(new RSAEngine(), new BouncyCastlePrecomputedOrDigestProxy(digest), digest.getDigestSize());
                        break;

                    default:
                        CryptoException.throwIt(CryptoException.NO_SUCH_ALGORITHM);
                        break;
                }
                break;
            }

            case Signature.SIG_CIPHER_ECDSA: {
                if( this.paddingAlgorithm != Cipher.PAD_NULL) {
                    CryptoException.throwIt(CryptoException.NO_SUCH_ALGORITHM);
                }
                engine = new DSADigestSigner( new ECDSASigner(), new BouncyCastlePrecomputedOrDigestProxy(digest));
                break;
            }

            case Signature.SIG_CIPHER_ECDSA_PLAIN: {
                if( this.paddingAlgorithm != Cipher.PAD_NULL) {
                    CryptoException.throwIt(CryptoException.NO_SUCH_ALGORITHM);
                }
                engine = new DSADigestSigner( new ECDSASigner(), new BouncyCastlePrecomputedOrDigestProxy(digest), PlainDSAEncoding.INSTANCE);
                break;
            }

            case Signature.SIG_CIPHER_DSA: {
                if( this.paddingAlgorithm != Cipher.PAD_NULL) {
                    CryptoException.throwIt(CryptoException.NO_SUCH_ALGORITHM);
                }
                engine = new DSADigestSigner(new DSASigner(), new BouncyCastlePrecomputedOrDigestProxy(digest));
                break;
            }
        }
    }

    private boolean isExternalMu() {
        return cipherAlgorithm == SignatureProxy.PREVIEW_SIG_CIPHER_ML_DSA_EXTERNAL_MU
                || cipherAlgorithm == SignatureProxy.PREVIEW_SIG_CIPHER_ML_DSA_EXTERNAL_MU_EXPAND_SEED;
    }

    // Only sign() and verify() supply the complete external mu. Signature.update() is rejected.
    private static final class MLDSAExternalMuSigner extends MLDSASigner {
        private final byte[] mu = new byte[ML_DSA_MU_LENGTH];

        public void update(byte[] input, int offset, int length) {
            if (length != ML_DSA_MU_LENGTH) {
                CryptoException.throwIt(CryptoException.ILLEGAL_USE);
            }
            Util.arrayCopyNonAtomic(input, (short) offset, mu, (short) 0, ML_DSA_MU_LENGTH);
        }

        public byte[] generateSignature() throws org.bouncycastle.crypto.CryptoException {
            return generateMuSignature(mu);
        }

        public boolean verifySignature(byte[] signature) {
            return verifyMuSignature(mu, signature);
        }

        public void reset() {
            super.reset();
            Util.arrayFillNonAtomic(mu, (short) 0, ML_DSA_MU_LENGTH, (byte) 0);
        }
    }

    private boolean isRawECDSAWithoutHash() {
        return algorithm == MessageDigest.ALG_NULL && cipherAlgorithm == Signature.SIG_CIPHER_ECDSA && paddingAlgorithm == Cipher.PAD_NULL;
    }

    public void init(Key theKey, byte theMode) throws CryptoException {
        if (theKey == null) {
            CryptoException.throwIt(CryptoException.UNINITIALIZED_KEY);
        }
        if (!theKey.isInitialized()) {
            CryptoException.throwIt(CryptoException.UNINITIALIZED_KEY);
        }
        if (!(theKey instanceof KeyWithParameters)) {
            CryptoException.throwIt(CryptoException.ILLEGAL_VALUE);
        }
        if (engine instanceof MLDSASigner) {
            boolean validKey = (theMode == MODE_SIGN && theKey instanceof MLDSAPrivateKeyImpl)
                    || (theMode == MODE_VERIFY && theKey instanceof MLDSAPublicKeyImpl);
            if (!validKey) {
                CryptoException.throwIt(CryptoException.ILLEGAL_VALUE);
            }
            if (theMode == MODE_SIGN && ((MLDSAPrivateKeyImpl) theKey).isSeed()
                    && cipherAlgorithm != SignatureProxy.PREVIEW_SIG_CIPHER_ML_DSA_EXPAND_SEED
                    && cipherAlgorithm != SignatureProxy.PREVIEW_SIG_CIPHER_ML_DSA_EXTERNAL_MU_EXPAND_SEED) {
                CryptoException.throwIt(CryptoException.ILLEGAL_USE);
            }
        }
        
        
        if((engine instanceof ISO9796d2Signer) || (theMode != MODE_SIGN)) {
            KeyWithParameters key = (KeyWithParameters) theKey;
            engine.init(theMode == MODE_SIGN, key.getParameters());
        } else {
            ParametersWithRandom params;
            params = new ParametersWithRandom(((KeyWithParameters) theKey).getParameters(), new SecureRandomNullProvider());
            if (engine instanceof MLDSASigner) {
                params.getRandom().setSeed(SecureRandom.getSeed(32));
            }
            engine.init(theMode == MODE_SIGN, params);
        }
        this.key = theKey;
        isInitialized = true;
    }

    public void init(Key theKey, byte theMode, byte[] bArray, short bOff, short bLen) throws CryptoException {
        if (!(engine instanceof MLDSAContextSigner) || bLen < 0 || bLen > 255) {
            CryptoException.throwIt(CryptoException.ILLEGAL_VALUE);
        }
        byte[] context = new byte[bLen];
        Util.arrayCopyNonAtomic(bArray, bOff, context, (short) 0, bLen);
        MLDSAContextSigner signer = (MLDSAContextSigner) engine;
        signer.context = bLen == 0 ? null : context;
        try {
            init(theKey, theMode);
        } finally {
            signer.context = null;
        }
    }

    private static final class MLDSAContextSigner extends MLDSASigner {
        private byte[] context;
        private CipherParameters defaultParameters;
        private boolean forSigning;

        public void init(boolean forSigning, CipherParameters params) {
            // BC calls reset() inside init(), before the first message.
            defaultParameters = null;
            if (context == null) {
                super.init(forSigning, params);
            } else {
                super.init(forSigning, new ParametersWithContext(params, context));
                this.forSigning = forSigning;
                defaultParameters = params;
            }
        }

        public void reset() {
            if (defaultParameters == null) {
                super.reset();
            } else {
                // Restore the empty context with the same key and random source.
                CipherParameters params = defaultParameters;
                defaultParameters = null;
                super.init(forSigning, params);
            }
        }
    }

    public short getLength() throws CryptoException {
        if (!isInitialized) {
            CryptoException.throwIt(CryptoException.INVALID_INIT);
        }
        if (!key.isInitialized()) {
            CryptoException.throwIt(CryptoException.UNINITIALIZED_KEY);
        }
        if (engine instanceof MLDSASigner) {
            return ((MLDSAKeyImpl) key).set.signatureBytes;
        }
        if (isRawECDSAWithoutHash()) {
            return getECDSASignatureLength();
        }
        switch (algorithm) {
            case ALG_RSA_SHA_ISO9796:
            case ALG_RSA_SHA_PKCS1:
            case ALG_RSA_SHA_224_PKCS1:
            case ALG_RSA_SHA_256_PKCS1:
            case ALG_RSA_SHA_384_PKCS1:
            case ALG_RSA_SHA_512_PKCS1:
            case ALG_RSA_SHA_PKCS1_PSS:
            case ALG_RSA_SHA_224_PKCS1_PSS:
            case ALG_RSA_SHA_256_PKCS1_PSS:
            case ALG_RSA_SHA_384_PKCS1_PSS:
            case ALG_RSA_SHA_512_PKCS1_PSS:
            case ALG_RSA_MD5_PKCS1:
            case ALG_RSA_MD5_PKCS1_PSS:
            case ALG_RSA_RIPEMD160_ISO9796:
            case ALG_RSA_RIPEMD160_PKCS1:
            case ALG_RSA_RIPEMD160_PKCS1_PSS:
                return (short)(key.getSize()>>3);

            case ALG_DSA_SHA:
            case ALG_ECDSA_SHA:
            case ALG_ECDSA_SHA_256:
            case ALG_ECDSA_SHA_224:
            case ALG_ECDSA_SHA_384:
            case ALG_ECDSA_SHA_512:
                // x,y + der payload
                return getECDSASignatureLength();
        }
        return 0;
    }

    private short getECDSASignatureLength() {
        int keySizeInByte =key.getSize() / 8;
        int signatureSize = keySizeInByte * 2; // r, s
        return (short) (signatureSize + 8); // with payload
    }

    public byte getAlgorithm() {
        return algorithm;
    }

    public void update(byte[] inBuff, short inOffset, short inLength) throws CryptoException {
        if (!isInitialized) {
            CryptoException.throwIt(CryptoException.INVALID_INIT);
        }
        if (key instanceof MLDSAKeyImpl && !key.isInitialized()) {
            CryptoException.throwIt(CryptoException.UNINITIALIZED_KEY);
        }
        if (isExternalMu()) {
            CryptoException.throwIt(CryptoException.ILLEGAL_USE);
        }
        engine.update(inBuff, inOffset, inLength);
    }

    public short sign(byte[] inBuff, short inOffset, short inLength, byte[] sigBuff, short sigOffset) throws CryptoException {
        if (isRecovery) {
            CryptoException.throwIt(CryptoException.ILLEGAL_USE);
        }
        if (!isInitialized) {
            CryptoException.throwIt(CryptoException.INVALID_INIT);
        }
        if (key instanceof MLDSAPublicKeyImpl) {
            CryptoException.throwIt(CryptoException.INVALID_INIT);
        }
        if (key instanceof MLDSAKeyImpl && !key.isInitialized()) {
            CryptoException.throwIt(CryptoException.UNINITIALIZED_KEY);
        }
        engine.update(inBuff, inOffset, inLength);
        byte[] sig;
        try {
            sig = engine.generateSignature();
            Util.arrayCopyNonAtomic(sig, (short) 0, sigBuff, sigOffset, (short) sig.length);
            return (short) sig.length;
        } catch (org.bouncycastle.crypto.CryptoException ex) {
            CryptoException.throwIt(CryptoException.ILLEGAL_USE);
        } catch (DataLengthException ex) {
            CryptoException.throwIt(CryptoException.ILLEGAL_VALUE);
        } finally {
            engine.reset();
        }
        return -1;
    }

    public boolean verify(byte[] inBuff, short inOffset, short inLength, byte[] sigBuff, short sigOffset, short sigLength) throws CryptoException {
        if (isRecovery) {
            CryptoException.throwIt(CryptoException.ILLEGAL_USE);
        }
        if (!isInitialized) {
            CryptoException.throwIt(CryptoException.INVALID_INIT);
        }
        if (key instanceof MLDSAPrivateKeyImpl) {
            CryptoException.throwIt(CryptoException.INVALID_INIT);
        }
        if (key instanceof MLDSAKeyImpl && !key.isInitialized()) {
            CryptoException.throwIt(CryptoException.UNINITIALIZED_KEY);
        }
        engine.update(inBuff, inOffset, inLength);
        byte[] sig = new byte[sigLength];
        Util.arrayCopyNonAtomic(sigBuff, sigOffset, sig, (short) 0, sigLength);
        boolean b = engine.verifySignature(sig);
        engine.reset();
        return b;
    }

    public short beginVerify(byte[] sigAndRecDataBuff, short buffOffset, short sigLength) throws CryptoException {
        if (!isRecovery) {
            CryptoException.throwIt(CryptoException.ILLEGAL_USE);
        }
        if (!isInitialized) {
            CryptoException.throwIt(CryptoException.INVALID_INIT);
        }
        preSig = JCSystem.makeTransientByteArray(sigLength, JCSystem.CLEAR_ON_RESET);
        Util.arrayCopyNonAtomic(sigAndRecDataBuff, buffOffset, preSig, (short) 0, sigLength);
        try {
            ((SignerWithRecovery) engine).updateWithRecoveredMessage(preSig);
            return (short) ((SignerWithRecovery) engine).getRecoveredMessage().length;
        } catch (Exception ex) {
            CryptoException.throwIt(CryptoException.ILLEGAL_VALUE);
        }
        return -1;
    }

    public short sign(byte[] inBuff, short inOffset, short inLength, byte[] sigBuff, short sigOffset, short[] recMsgLen,
            short recMsgLenOffset) throws CryptoException {
        if (!isRecovery) {
            CryptoException.throwIt(CryptoException.ILLEGAL_USE);
        }
        if (!isInitialized) {
            CryptoException.throwIt(CryptoException.INVALID_INIT);
        }
        engine.update(inBuff, inOffset, inLength);
        byte[] sig;
        try {
            // there is no direct way to obtain encoded message length
            Field messageLengthField = engine.getClass().getDeclaredField("messageLength");
            messageLengthField.setAccessible(true);

            // Need to read messageLength before it is cleared in generateSignature()
            int messageLength = messageLengthField.getInt(engine);
            sig = engine.generateSignature();
            Util.arrayCopyNonAtomic(sig, (short) 0, sigBuff, sigOffset, (short) sig.length);

            int keyBits = key.getSize();
            int digSize = digest.getDigestSize();
            int t = 0;

            // Check if trailer is implicit
            if( isImplicitTrailer) {
                // trailer size is 8 bits
                t = 8;
            }
            else {
                // trailer size is 16 bits
                t = 16;
            }

            int x = (digSize + messageLength) * 8 + t + 4 - keyBits;
            int mR = messageLength;
            // Check if partial recoverable message
            if (x > 0) {
                mR = messageLength - ((x + 7) / 8);
            }

            recMsgLen[recMsgLenOffset] = (short) mR;
            return (short) sig.length;
        } catch (org.bouncycastle.crypto.CryptoException ex) {
            CryptoException.throwIt(CryptoException.ILLEGAL_USE);
        } catch (DataLengthException ex) {
            CryptoException.throwIt(CryptoException.ILLEGAL_VALUE);
        } catch (Exception ex) {
            CryptoException.throwIt(CryptoException.ILLEGAL_USE);
        } finally {
            engine.reset();
        }
        return -1;
    }

    public boolean verify(byte[] inBuff, short inOffset, short inLength) throws CryptoException {
        if(!isRecovery){
            CryptoException.throwIt(CryptoException.ILLEGAL_USE);
        }
        if(preSig == null){
            CryptoException.throwIt(CryptoException.ILLEGAL_USE);
        }
        if (!isInitialized) {
            CryptoException.throwIt(CryptoException.INVALID_INIT);
        }
        engine.update(inBuff, inOffset, inLength);
        boolean b = engine.verifySignature(preSig);
        engine.reset();
        return b;
    }

    public void setInitialDigest(byte[] bytes, short s, short s1, byte[] bytes1, short s2, short s3) throws CryptoException {
        if (engine instanceof MLDSASigner) {
            CryptoException.throwIt(CryptoException.ILLEGAL_USE);
        }
        throw new UnsupportedOperationException("Not supported yet."); 
    }

    public short signPreComputedHash(byte[] hashBuff,
                            short hashOffset,
                            short hashLength,
                            byte[] sigBuff,
                            short sigOffset) throws CryptoException {
        try {
            if((engine instanceof RSADigestSigner) || (engine instanceof DSADigestSigner) || (engine instanceof PSSSigner)) {
                // set precomputed hava value - BouncyCastle specific
                 Field h = engine.getClass().getDeclaredField(engine instanceof PSSSigner ? "contentDigest1" : "digest");
                 h.setAccessible(true);
                 Object digestObject = h.get(engine);
                 digestObject.getClass().getMethod("setPrecomputedValue", new Class[]{byte[].class, int.class, int.class})
                         .invoke(digestObject, new Object[]{hashBuff,hashOffset,hashLength});
                 return sign(null, (short) 0, (short) 0, sigBuff, sigOffset);
            }
        } catch(ReflectiveOperationException e) {}
        
        CryptoException.throwIt(CryptoException.ILLEGAL_USE);
        return 0;
    }
    
    public boolean verifyPreComputedHash(byte[] hashBuff, short hashOffset, short hashLength, byte[] sigBuff, short sigOffset, short sigLength) throws CryptoException {
        try {
            if((engine instanceof RSADigestSigner) || (engine instanceof DSADigestSigner) || (engine instanceof PSSSigner)) {
                // set precomputed hava value - BouncyCastle specific
                 Field h = engine.getClass().getDeclaredField(engine instanceof PSSSigner ? "contentDigest1" : "digest");
                 h.setAccessible(true);
                 Object digestObject = h.get(engine);
                 digestObject.getClass().getMethod("setPrecomputedValue", new Class[]{byte[].class, int.class, int.class})
                         .invoke(digestObject, new Object[]{hashBuff,hashOffset,hashLength});
                 return verify(null, (short) 0, (short) 0, sigBuff, sigOffset, sigLength);
            }
        } catch(ReflectiveOperationException e) {
        }
        
        CryptoException.throwIt(CryptoException.ILLEGAL_USE);
        return false;
    }
    
    public byte getPaddingAlgorithm() {
        switch (this.algorithm){
            case ALG_RSA_MD5_PKCS1:
            case ALG_RSA_RIPEMD160_PKCS1:
            case ALG_RSA_SHA_PKCS1:
            case ALG_RSA_SHA_224_PKCS1:
            case ALG_RSA_SHA_256_PKCS1:
            case ALG_RSA_SHA_384_PKCS1:
            case ALG_RSA_SHA_512_PKCS1:
                return Cipher.PAD_PKCS1;

            case ALG_RSA_MD5_PKCS1_PSS:
            case ALG_RSA_RIPEMD160_PKCS1_PSS:
            case ALG_RSA_SHA_PKCS1_PSS:
            case ALG_RSA_SHA_224_PKCS1_PSS:
            case ALG_RSA_SHA_256_PKCS1_PSS:
            case ALG_RSA_SHA_384_PKCS1_PSS:
            case ALG_RSA_SHA_512_PKCS1_PSS:
                return Cipher.PAD_PKCS1_PSS;

            case ALG_RSA_MD5_RFC2409:
            case ALG_RSA_SHA_RFC2409:
                return Cipher.PAD_RFC2409;

            case ALG_RSA_SHA_ISO9796:
                return Cipher.PAD_ISO9796;

            case ALG_RSA_SHA_ISO9796_MR:
                return Cipher.PAD_ISO9796_MR;

            default:
                return Cipher.PAD_NULL;
        }
    }

    public byte getCipherAlgorithm() {
        switch(this.algorithm) {
            case UNDEFINED_SIG_ALG:
                return this.cipherAlgorithm;

            case Signature.ALG_ECDSA_SHA:
            case Signature.ALG_ECDSA_SHA_224:
            case Signature.ALG_ECDSA_SHA_256:
            case Signature.ALG_ECDSA_SHA_384:
            case Signature.ALG_ECDSA_SHA_512:
                return Signature.SIG_CIPHER_ECDSA;

            case Signature.ALG_RSA_SHA_ISO9796:
            case Signature.ALG_RSA_SHA_ISO9796_MR:
            case Signature.ALG_RSA_SHA_PKCS1:
            case Signature.ALG_RSA_SHA_PKCS1_PSS:
            case Signature.ALG_RSA_SHA_RFC2409:
            case Signature.ALG_RSA_SHA_224_PKCS1:
            case Signature.ALG_RSA_SHA_224_PKCS1_PSS:
            case Signature.ALG_RSA_SHA_256_PKCS1:
            case Signature.ALG_RSA_SHA_256_PKCS1_PSS:
            case Signature.ALG_RSA_SHA_384_PKCS1:
            case Signature.ALG_RSA_SHA_384_PKCS1_PSS:
            case Signature.ALG_RSA_SHA_512_PKCS1:
            case Signature.ALG_RSA_SHA_512_PKCS1_PSS:
            case Signature.ALG_RSA_MD5_PKCS1:
            case Signature.ALG_RSA_MD5_PKCS1_PSS:
            case Signature.ALG_RSA_MD5_RFC2409:
            case Signature.ALG_RSA_RIPEMD160_ISO9796:
            case Signature.ALG_RSA_RIPEMD160_ISO9796_MR:
            case Signature.ALG_RSA_RIPEMD160_PKCS1:
            case Signature.ALG_RSA_RIPEMD160_PKCS1_PSS:
                return Signature.SIG_CIPHER_RSA;

            case Signature.ALG_DSA_SHA:
                return Signature.SIG_CIPHER_DSA;

        }

        return 0;

    }

    public byte getMessageDigestAlgorithm() {
        switch(this.algorithm){
            case UNDEFINED_SIG_ALG:
                // Signature instance created from md, cipher and padding algorithm
                return this.messageDigestAlgorithm;

            // Signature instance created directly from signature algorithm
            case Signature.ALG_ECDSA_SHA:
            case Signature.ALG_RSA_SHA_ISO9796:
            case Signature.ALG_RSA_SHA_ISO9796_MR:
            case Signature.ALG_RSA_SHA_PKCS1:
            case Signature.ALG_RSA_SHA_PKCS1_PSS:
            case Signature.ALG_RSA_SHA_RFC2409:
            case Signature.ALG_DSA_SHA:
                return MessageDigest.ALG_SHA;

            case Signature.ALG_ECDSA_SHA_224:
            case Signature.ALG_RSA_SHA_224_PKCS1:
            case Signature.ALG_RSA_SHA_224_PKCS1_PSS:
                return MessageDigest.ALG_SHA_224;

            case Signature.ALG_ECDSA_SHA_256:
            case Signature.ALG_RSA_SHA_256_PKCS1:
            case Signature.ALG_RSA_SHA_256_PKCS1_PSS:
                return MessageDigest.ALG_SHA_256;

            case Signature.ALG_ECDSA_SHA_384:
            case Signature.ALG_RSA_SHA_384_PKCS1:
            case Signature.ALG_RSA_SHA_384_PKCS1_PSS:
                return MessageDigest.ALG_SHA_384;

            case Signature.ALG_ECDSA_SHA_512:
            case Signature.ALG_RSA_SHA_512_PKCS1:
            case Signature.ALG_RSA_SHA_512_PKCS1_PSS:
                return MessageDigest.ALG_SHA_512;

            case Signature.ALG_RSA_MD5_PKCS1:
            case Signature.ALG_RSA_MD5_PKCS1_PSS:
            case Signature.ALG_RSA_MD5_RFC2409:
                return MessageDigest.ALG_MD5;

            case Signature.ALG_RSA_RIPEMD160_ISO9796:
            case Signature.ALG_RSA_RIPEMD160_ISO9796_MR:
            case Signature.ALG_RSA_RIPEMD160_PKCS1:
            case Signature.ALG_RSA_RIPEMD160_PKCS1_PSS:
                return MessageDigest.ALG_RIPEMD160;
        }

        return MessageDigest.ALG_NULL;
    }   
}
