import { readFileSync, writeFileSync } from "fs";
import { ApkSigner, SigningKey } from "apk_sign_ts";

const apk = readFileSync(process.argv[2]);
const key = readFileSync(process.argv[3], "utf8");
const cert = readFileSync(process.argv[4], "utf8");
const signer = new ApkSigner({
  signingKey: SigningKey.fromPEM(key, cert),
  digestAlgorithm: "SHA-256",
});
const result = await signer.sign(apk);
writeFileSync(process.argv[5], result.signedApk);
console.log("signed", result.signedApk.length);
