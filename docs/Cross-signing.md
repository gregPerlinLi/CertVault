# Cross-signing CAs

[中文](Cross-signing_CN.md)

A cross certificate lets devices that trust one root also trust certificates of another CA. The name and key of that CA stay the same, so certificates it issued need not be replaced. Both CAs must be on this platform with their private keys.

| Goal | CA that devices already trust (signs) | CA they should trust as well |
|---|---|---|
| Replace a root: devices without the new root accept certificates below it | Old root | New root |
| Keep existing certificates: devices with only the new root accept them | New root | Existing intermediate CA |

If you can install the new root on every device (MDM, group policy), do that instead: it is simpler.

## Signing

1. Open **Administration → Cross-signing** and choose both CAs. The page says in one sentence who will trust what; check the direction.
2. If both CAs are yours, or you are a superadmin, enter your password and sign.
3. If only one is yours, send a request. The owner of the other CA or a superadmin approves it, then you sign with your password. An approval covers exactly these CAs, this direction and validity, works once, and expires after 7 days. It can be withdrawn until it is used. Unanswered requests expire after 30 days.

The certificate never outlives either CA, and a signing CA that allows too few levels is refused. Devices from Apple do not support Ed25519 CAs.

## Deploying the chain

Servers have to send the cross certificate; Firefox, Go and Java do not fetch it by themselves. When exporting an SSL certificate, choose the root under **Root the devices trust**, then download the full chain without the root. During a root replacement, deploy the chain ending at the **old** root: devices trusting either root accept it. Once the new root is installed everywhere, go back to the default chain.

Do not put several chains into one file: OpenSSL and GnuTLS may then fail, depending on the order.

`/pki/ca/{uuid}.p7c` serves the certificates other CAs signed for a CA (PKCS#7). Its address is not written into issued certificates.

The **Trust constellation** on the dashboard shows cross-signings as dashed arrows, and the expiry runway lists cross certificates about to expire. The chain analysis under **Tools** shows every root a certificate validates to.

## Ending it

In the details of the CA, tab **Certificates**:

- **Stop publishing** leaves the certificate valid, but new exports no longer use it.
- **Revoke** puts this one certificate on the CRL of the CA that signed it. The CA keeps working. Many clients do not check CRLs, so also remove the cross certificate from the servers.

Revoking an intermediate CA revokes its cross certificates too. A root cannot be revoked; if its key leaked, revoke each of its cross certificates with that reason.
