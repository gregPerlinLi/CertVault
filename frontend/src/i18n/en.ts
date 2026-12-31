const en = {
  filter: {
    label: "Filters",
    clear: "Clear filters",
    status: "Status",
    algorithm: "Algorithm",
    caType: "CA type",
    availability: "Availability",
    role: "Role",
    anyStatus: "Any status",
    anyAlgorithm: "Any algorithm",
    anyType: "Any type",
    anyAvailability: "Enabled or not",
    anyRole: "Any role",
    pending: "Not yet valid",
    active: "Valid",
    expiring: "Expiring",
    expired: "Expired",
    root: "Root CA",
    intermediate: "Intermediate CA",
    enabled: "Enabled",
    disabled: "Disabled",
    revoked: "Revoked"
  },
  common: {
    cancel: "Cancel",
    confirm: "Confirm",
    save: "Save",
    update: "Update",
    refresh: "Refresh",
    search: "Search",
    close: "Close",
    done: "Done",
    retry: "Retry",
    delete: "Delete",
    edit: "Edit",
    copy: "Copy",
    copied: "Copied to clipboard",
    copyFailed: "Copy failed, please copy it manually",
    noChanges: "No changes found",
    validationError: "Validation error",
    daysSuffix: " day(s)",
    days: "{n} days",
    never: "Never",
    none: "None",
    unknown: "Unknown",
    selected: "{n} selected",
    loadComponentFailed: "Failed to load the table component"
  },
  notify: {
    success: "Success",
    info: "Info",
    warn: "Warning",
    error: "Error"
  },
  role: {
    user: "User",
    admin: "Admin",
    superadmin: "Superadmin"
  },
  cross: {
    intro:
      "Devices that trust one root also trust certificates of another CA, without installing a new root or reissuing certificates.",
    uses: {
      newRoot: {
        title: "Replace a root",
        body: "The old root signs the new one. Devices without the new root also trust certificates below it."
      },
      intermediate: {
        title: "Keep existing certificates",
        body: "The new root signs an existing intermediate CA. Devices with only the new root also trust certificates already issued."
      }
    },
    new: "Cross-sign",
    dlgTitle: "Cross-sign a CA",
    dlgSubtitle: "One CA vouches for another",
    issuer: "CA that devices already trust",
    issuerHint: "It signs the cross certificate.",
    subject: "CA that devices should trust as well",
    subjectHint:
      "Its name and key stay the same; certificates it issued are not affected.",
    swap: "Swap",
    expiry: "Validity",
    mine: "My CA",
    effect:
      "Devices that trust “{issuer}” will also trust certificates issued by “{subject}”.",
    until: "Valid until {date}, never longer than either CA",
    affected:
      "Covers {cas} CAs below it and {certs} valid certificates it issued itself",
    replaces:
      "Replaces the existing cross certificate between them; chains already deployed keep working until it expires",
    apple:
      "One of the CAs uses Ed25519, which Apple devices do not support: iPhone, iPad and Mac cannot use this chain",
    note: "Note",
    approvalHint:
      "One of the CAs belongs to {name}. They or a superadmin must approve, then you complete the signing.",
    sign: "Sign",
    signAgain: "Sign again",
    request: "Send request",
    requested: "Sent, waiting for approval by {name}",
    signed:
      "Cross certificate signed. You can now choose the trusted root when exporting chains",
    failed: "Action failed",
    loadFailed: "Failed to load",
    requests: "Requests",
    requestsDesc:
      "When only one of the CAs is yours, the other side has to approve.",
    filterAll: "All",
    filterOpen: "Open",
    empty: "No cross-signing requests yet.",
    signedBy: "Signed by {name}",
    openUntil: "Open until {date}",
    col: { cas: "CAs", requester: "Requested by", status: "Status" },
    status: {
      PENDING: "Waiting for approval",
      APPROVED: "Approved, to be signed",
      REJECTED: "Rejected",
      CANCELLED: "Cancelled",
      USED: "Signed",
      EXPIRED: "Expired"
    },
    modes: {
      approve: "Approve cross-signing",
      reject: "Reject cross-signing",
      sign: "Complete cross-signing"
    },
    actions: { approve: "Approve", reject: "Reject", sign: "Sign" },
    approveHint:
      "The requester can then sign exactly this, once, within 7 days. You can withdraw the approval before that, and revoke the certificate afterwards.",
    decisionNote: "Comment (optional)",
    decided: { approve: "Approved", reject: "Rejected" },
    withdraw: "Withdraw approval",
    cancel: "Cancel request",
    cancelHeader: "Cancel request",
    cancelMessage:
      "Cancel this cross-signing request? You can send a new one later.",
    cancelled: "Request cancelled",
    certificate: "Cross certificate",
    certificates: "Certificates",
    sections: {
      own: "Certificates of this CA",
      signed: "Cross certificates for other CAs"
    },
    kinds: {
      SELF: "Self-signed root",
      PARENT: "Issued by its parent {name}",
      EXTERNAL: "Issued by a CA outside this platform",
      CROSS: "Cross-signed by {name}"
    },
    signedFor: "For {name}",
    unpublished: "Not published",
    replaced: "Earlier version",
    download: "Download",
    publish: "Publish",
    unpublish: "Stop publishing",
    publishDone: "Published, exported chains can use it",
    unpublishDone: "No longer published; deployed chains are not affected",
    revokeHint:
      "Revokes only this cross certificate. The CA keeps working, but devices relying on it lose trust. This cannot be undone.",
    revokeDone: "Cross certificate revoked",
    bundle: "Download .p7c",
    bundleHint:
      "Certificate from the parent and published cross certificates (PKCS#7)"
  },
  nav: {
    messages: "Messages",
    unread: "unread",
    cliRequests: "CLI requests",
    waiting: "waiting",
    cross: "Cross-signing",
    integrations: "API & integrations",
    privkeyLink: "Download private key",
    label: "Main navigation",
    overview: "Overview",
    dashboard: "Dashboard",
    certificates: "Certificates",
    caCerts: "CA certificates",
    sslCerts: "SSL certificates",
    administration: "Administration",
    users: "Users",
    groups: "Groups",
    binding: "CA binding",
    tools: "Certificate tools",
    sessions: "Sessions & tokens",
    audit: "Audit log",
    settings: "System settings",
    account: "My account",
    profile: "Profile",
    security: "Security",
    apiDocs: "API docs",
    viewAs: "{role} view",
    openMenu: "Open navigation",
    pin: "Pin the sidebar",
    float: "Use a floating sidebar",
    home: "{app} home"
  },
  header: {
    themeAuto: "Theme: follow system",
    themeLight: "Theme: light",
    themeDark: "Theme: dark",
    switchLang: "切换到中文",
    langShort: "中",
    userMenu: "Account menu"
  },
  palette: {
    title: "Command palette",
    open: "Search or run a command",
    placeholder: "Type a command, certificate or CA…",
    actions: "Actions",
    goTo: "Go to",
    interface: "Interface and account",
    all: "Show all {n} results",
    empty: "Nothing matches",
    searching: "Searching",
    failed: "The certificates could not be searched. Try again later.",
    results: "{n} results",
    select: "Select",
    run: "Run",
    close: "Close"
  },
  auth: {
    passkey: "Sign in with a passkey",
    title: "Sign in to {app}",
    subtitle: "Your private certificate authority",
    username: "Username or email",
    password: "Password",
    signIn: "Sign in",
    signingIn: "Signing in",
    signedIn: "Signed in",
    signInFailed: "Sign-in failed",
    or: "or",
    continueWith: "Continue with {name}",
    signOut: "Sign out",
    signOutHeader: "Sign out",
    signOutMessage: "Sign out of {app} on this device?",
    signingOut: "Signing out",
    signedOut: "Signed out",
    signOutFailed: "Sign-out failed",
    oidcFailed: "Failed to load sign-in providers",
    authFailed: "Session could not be restored",
    unknownError: "Unknown error"
  },
  notFound: {
    code: "404",
    title: "This page drifted out of orbit",
    body: "The address you followed does not exist in this vault.",
    home: "Back to home"
  },
  dashboard: {
    morning: "Good morning, {name}",
    afternoon: "Good afternoon, {name}",
    evening: "Good evening, {name}",
    loadFailed: "Failed to load dashboard data",
    stats: {
      label: "Totals",
      bindedCa: "CAs available to you",
      reqSsl: "Your SSL certificates",
      allUsr: "Users",
      reqCa: "CAs you issued",
      allCa: "All CA certificates",
      allSsl: "All SSL certificates"
    },
    sky: {
      title: "Trust constellation",
      subtitle: "Roots anchor, CAs relay, certificates burn until they expire",
      roots: "Root CAs",
      intermediates: "Intermediate CAs",
      leaves: "SSL certificates",
      live: "Healthy",
      expiring: "Expires in 30 days",
      expired: "Expired",
      pending: "Not yet valid",
      disabled: "Disabled",
      empty:
        "No certificates yet. Request one and it will appear here as a star.",
      truncated: "Showing the first {n} of each kind",
      remaining: "{n} days left",
      openHint: "Select a star to see its details",
      foreign: "CA of another admin",
      ownedBy: "Owned by {name}",
      shapes: "Legend",
      kind: {
        root: "Root CA",
        mid: "Intermediate CA",
        issuer: "Leaf CA",
        leaf: "SSL certificate"
      }
    },
    runway: {
      title: "Expiry runway",
      subtitle: "Next 90 days",
      clear: "Nothing expires in the next 90 days.",
      daysLeft: "{n} d left",
      today: "Expires today",
      expiredAgo: "Expired {n} d ago",
      scale0: "Today",
      scale30: "30 d",
      scale60: "60 d",
      scale90: "90 d"
    },
    actions: {
      title: "Quick actions",
      requestSsl: "Request SSL certificate",
      requestCa: "Request CA certificate",
      importCa: "Import CA",
      bindUsers: "Bind users to a CA",
      manageUsers: "Manage users",
      apiTokens: "API tokens",
      profile: "Edit profile"
    },
    sessions: {
      title: "Recent sign-ins",
      viewAll: "All sessions",
      online: "Online",
      current: "This device",
      empty: "No sign-in records."
    }
  },
  cert: {
    ca: "CA",
    ssl: "SSL",
    total: "{n} certificates",
    requestNew: "Request certificate",
    uploadNew: "Import CA",
    searchPlaceholder: "Search comment, owner or UUID…",
    fetchFailed: "Failed to load certificates",
    empty: "No certificates match.",
    col: {
      comment: "Comment",
      owner: "Owner",
      status: "Status",
      expires: "Expires",
      actions: "Actions"
    },
    status: {
      disabled: "Disabled",
      root: "Root",
      external: "External issuer",
      leaf: "No sub-CA",
      notYet: "Not yet valid",
      expired: "Expired",
      revoked: "Revoked",
      active: "Valid",
      expiring: "Expiring"
    },
    renewRevoked:
      "This certificate has been revoked and cannot be renewed. Request a new one, which gets a new private key.",
    renewExternal:
      "This CA was issued outside this platform and cannot be renewed here. Ask its issuer for a new certificate, then import it again.",
    op: {
      details: "Details",
      export: "Export",
      renew: "Renew",
      enable: "Enable",
      disable: "Disable",
      editComment: "Edit comment",
      revoke: "Revoke",
      delete: "Delete"
    },
    toggle: {
      header: "Change availability",
      enableMessage: "Enable this CA so it can issue certificates again?",
      disableMessage:
        "Disable this CA? It will stop issuing new certificates until enabled.",
      progress: "Updating availability",
      done: "Availability updated",
      failed: "Failed to change availability"
    },
    del: {
      header: "Delete certificate",
      message: 'Delete "{name}"? This cannot be undone.',
      progress: "Deleting",
      done: "Certificate deleted",
      failed: "Failed to delete",
      alsoRevoke: "Also revoke",
      alsoRevokeHint:
        "The certificate has not expired yet. Put it on the CRL first (reason: cessation of operation) so relying parties stop trusting it."
    }
  },
  request: {
    titleCa: "Request CA certificate",
    titleSsl: "Request SSL certificate",
    subtitleCa: "Issue a new root or intermediate CA",
    subtitleSsl: "Issue a server certificate from a CA you can use",
    secIssuer: "Issuer and key",
    secSubject: "Subject",
    secValidity: "Validity and names",
    ca: "Issuing CA",
    caHintCa: "Leave empty to create a self-signed root CA",
    allowSubCa: "Allow sub-CAs",
    algorithm: "Algorithm",
    keySize: "Key size",
    country: "Country",
    province: "Province / state",
    city: "City",
    organization: "Organization",
    orgUnit: "Organizational unit",
    commonName: "Common name",
    expiry: "Valid for",
    san: "Subject alternative names",
    sanType: "Type",
    sanValue: "Value",
    sanAdd: "Add name",
    sanRemove: "Remove name",
    sanInvalid: 'Invalid {type}: "{value}"',
    sanTypes: {
      DNS_NAME: "DNS name",
      IP_ADDRESS: "IP address",
      URI: "URI",
      EMAIL: "Email",
      DIRECTORY_NAME: "Directory name",
      EDI_PARTY_NAME: "EDI party name"
    },
    sanEg: {
      DNS_NAME: "example.com",
      IP_ADDRESS: "10.0.0.1",
      URI: "https://example.com",
      EMAIL: "admin@example.com",
      DIRECTORY_NAME: "CN=Example,O=Example Org,C=CN",
      EDI_PARTY_NAME: "nameAssigner=Example,partyName=Example"
    },
    comment: "Comment",
    commentPlaceholder: "What is this certificate for?",
    egCountry: "CN",
    egProvince: "Guangdong",
    egCity: "Guangzhou",
    caRequired: "Choose an issuing CA",
    progress: "Requesting certificate",
    done: "Certificate issued",
    failed: "Request failed",
    submit: "Request"
  },
  renew: {
    titleCa: "Renew CA certificate",
    titleSsl: "Renew SSL certificate",
    label: "New validity",
    hint: "Choose how many days the renewed certificate stays valid.",
    progress: "Renewing",
    done: "Certificate renewed",
    failed: "Renewal failed",
    submit: "Renew",
    revokeOld: "Renew and revoke the old certificate",
    revokeOldHint:
      "The previous version goes on the CRL as superseded. Services still using it fail right away."
  },
  revoke: {
    titleSsl: "Revoke SSL certificate",
    titleCa: "Revoke intermediate CA",
    noteSsl:
      "The certificate goes on its CA's CRL, and clients that check revocation will reject it. Revocation cannot be undone.",
    noteCa:
      "Every version of this CA goes on its parent's CRL, and the CA is disabled. Certificates it issued fail on clients that check revocation. Revocation cannot be undone.",
    reason: "Reason",
    reasons: {
      r0: "Unspecified",
      r1: "Key compromise",
      r2: "CA compromise",
      r3: "Affiliation changed",
      r4: "Superseded",
      r5: "Cessation of operation",
      r9: "Privilege withdrawn"
    },
    reasonHints: {
      r0: "When no other reason applies",
      r1: "The private key is or may be compromised",
      r2: "The CA private key is or may be compromised",
      r3: "Subject name or organization changed",
      r4: "A replacement has been issued",
      r5: "The domain or service is retired",
      r9: "An administrator withdrew the authorization"
    },
    invalidityDate: "Compromise time",
    invalidityHint:
      "When the key is known or suspected to have been compromised. Optional.",
    allVersions: "Also revoke earlier versions",
    allVersionsHint: "Versions before a renewal share the current private key.",
    allVersionsForced:
      "Key compromise revokes every version of this certificate, since they share the private key.",
    confirm: "Confirm name",
    confirmHint: 'Type "{name}" to confirm.',
    submit: "Revoke",
    progress: "Revoking",
    done: "Revoked {n} serial number(s)",
    failed: "Revocation failed",
    crl: "Download CRL",
    crlHint: "Current certificate revocation list of this CA (DER)"
  },
  comment: {
    titleCa: "Edit CA comment",
    titleSsl: "Edit certificate comment",
    label: "Comment",
    required: "Comment is required",
    progress: "Saving comment",
    done: "Comment updated",
    failed: "Failed to update comment"
  },
  pfxCompat: {
    label: "Compatibility mode",
    desc: "For older Windows, macOS or devices that fail to import the PFX. Uses 3DES and SHA-1 instead of AES-256 and SHA-256.",
    warn: "3DES and SHA-1 are outdated and weaker. Use this only when the default PFX cannot be imported, and protect the file with a strong password."
  },
  exportDlg: {
    anchor: "Root the devices trust",
    anchorHint: "Chain: {path}",
    anchorUsual: "Default",
    anchorCross: "Through cross-signing",
    appleProfile: "Apple profile",
    profilePassword: "Private key password (asked when installing)",
    profileKeyHint:
      "Creates a .mobileconfig with the certificate and its private key, for client certificate authentication on iPhone, iPad and Mac. The key is encrypted with the password above, which is not stored in the file. For the macOS keychain it uses legacy 3DES encryption, so choose a strong password.",
    profileChain: "Also install the issuing CAs (chain)",
    exportProfile: "Export profile",
    titleCa: "Export CA certificate",
    titleSsl: "Export SSL certificate",
    certSection: "Certificate",
    certHint:
      "PEM files by default. The full chain includes the issuing CAs. DER is the binary form of the certificate.",
    der: "DER",
    keyFormat: "Private key format",
    pfxPassword: "PFX password (optional)",
    exportPfx: "Export PFX",
    single: "Certificate",
    chain: "Full chain",
    chainRoot: "Full chain + root",
    keySection: "Private key",
    keyHint:
      "Confirm your identity to download the private key. PFX bundles the certificate and the key. Keep the file secret.",
    password: "Account password",
    exportKey: "Export private key",
    progress: "Exporting",
    progressChain: "Exporting full chain",
    progressChainRoot: "Exporting full chain with root CA",
    done: "Certificate exported",
    doneChain: "Full chain exported",
    certFailed: "Failed to export certificate",
    keyProgress: "Exporting private key",
    keyDone: "Private key exported",
    keyFailed: "Failed to export private key"
  },
  appleProfile: {
    ed25519:
      "Apple devices (iOS, iPadOS, macOS) do not support Ed25519 certificates: iOS installs them but only shows the algorithm OID and cannot use them for TLS, and macOS refuses to import them. Use an RSA or EC certificate authority.",
    title: "Apple devices (iPhone, iPad, Mac)",
    hintCa:
      "Install the profile so the device trusts certificates issued by this CA and the CAs above it.",
    hintSsl:
      "Trust the CA chain that issued this certificate on a device, so services using it open without warnings.",
    qrLabel: "QR code of the profile download link",
    scan: "Scan with the Camera, open in Safari",
    step1: "Open the link in Safari and allow the profile download.",
    step2: "Go to Settings, tap Profile Downloaded and install it.",
    step3: "Turn on full trust:",
    trustPath: "Settings > General > About > Certificate Trust Settings",
    download: "Download .mobileconfig",
    copy: "Copy link",
    copied: "Copied",
    note: "The profile is unsigned, so it shows as Not Verified; that is expected. On a Mac, double-click it, approve it in System Settings > General > Device Management (Privacy & Security > Profiles on older versions), and if the browser still does not trust it, set the root to Always Trust in Keychain Access."
  },
  info: {
    titleCa: "CA certificate",
    titleSsl: "SSL certificate",
    basic: "Overview",
    detailed: "X.509 details",
    comment: "Comment",
    owner: "Owner",
    uuid: "UUID",
    parentCa: "Parent CA",
    caUuid: "Issuing CA",
    algorithm: "Algorithm",
    keySize: "Key size",
    notBefore: "Valid from",
    notAfter: "Valid until",
    lifetime: "Lifetime used",
    subject: "Subject",
    issuer: "Issuer",
    serial: "Serial number",
    extensions: "Extensions",
    selfSigned: "None (root)",
    externalIssuer: "A CA outside this platform",
    failed: "Failed to load certificate details",
    loading: "Parsing certificate…"
  },
  privkey: {
    sections: {
      key: "Private key",
      fingerprints: "Public key fingerprints",
      publicKey: "Public key",
      privateKey: "Private key parameters"
    },
    algorithm: "Algorithm",
    explicitCurve: "Explicit parameters (unnamed curve)",
    structure: "Structure",
    formats: {
      "PKCS#8": "PKCS#8 (generic private key)",
      "PKCS#1": "PKCS#1 (traditional RSA key)",
      SEC1: "SEC1 (traditional EC key)"
    },
    encoding: "Encoding",
    pemLabel: "PEM ({label})",
    embeddedPublic: "Contains public key",
    check: "Integrity check",
    checkPassed: "Passed",
    checkFailed: "Failed",
    checkNone: "Not needed",
    checkRsaHint: "n = p × q; the private exponent and CRT values all agree.",
    checkPubHint:
      "The public key derived from the private key matches the one stored in the file.",
    checkFailedHint:
      "The key parameters contradict each other. The file may be corrupted or tampered with; do not use it.",
    checkNoneHint:
      "The file has no public key to compare against; it was derived from the private key.",
    fpSha256: "SHA-256",
    fpPin: "SPKI pin (Base64)",
    fpKeyId: "Key identifier",
    fpHint:
      "Computed from the derived public key. Compare with a certificate's Subject Key Identifier or pin-sha256 to confirm the key and certificate are a pair.",
    publicPem: "Public key (PEM)",
    privatePem: "Private key (PKCS#8 PEM)",
    reveal: "Show",
    hide: "Hide",
    hiddenValue: "Hidden",
    sensitive:
      "The values below are secret and hidden by default. Make sure nobody can see your screen before showing or copying them.",
    param: {
      privateExponent: "Private exponent d",
      prime1: "Prime p",
      prime2: "Prime q",
      exponent1: "CRT exponent dP (d mod (p−1))",
      exponent2: "CRT exponent dQ (d mod (q−1))",
      coefficient: "CRT coefficient qInv (q⁻¹ mod p)",
      ecPrivate: "Private scalar d",
      xPrivate: "Private key",
      seed: "Private key seed"
    }
  },
  x509: {
    sections: {
      subject: "Issued to",
      issuer: "Issued by",
      validity: "Validity period",
      fingerprints: "Fingerprints",
      general: "Certificate",
      publicKey: "Public key info",
      extensions: "Extensions"
    },
    validity: { notBefore: "Issued on", notAfter: "Expires on" },
    version: "Version",
    serial: "Serial number",
    sigAlg: "Signature algorithm",
    signature: "Signature value",
    pkAlg: "Algorithm",
    pkSize: "Key size",
    pkBits: "{n} bits",
    pkCurve: "Curve",
    pkExponent: "Exponent",
    pkModulus: "Modulus",
    pkValue: "Public key",
    pkEncoded: "Public key (DER encoded, Base64)",
    sha256: "SHA-256",
    sha1: "SHA-1",
    critical: "Critical",
    showOid: "Show OIDs",
    unknownExt: "Unrecognized extension",
    noExtensions: "This certificate has no extensions.",
    unknownAttr: "Attribute {oid}",
    yes: "Yes",
    no: "No",
    unlimited: "Unlimited",
    attr: {
      CN: "Common name (CN)",
      O: "Organization (O)",
      OU: "Organizational unit (OU)",
      L: "Locality (L)",
      ST: "State / province (ST)",
      C: "Country (C)",
      E: "Email (E)",
      STREET: "Street",
      SERIALNUMBER: "Serial number",
      DC: "Domain component (DC)",
      UID: "User ID",
      T: "Title",
      GIVENNAME: "Given name",
      SURNAME: "Surname",
      INITIALS: "Initials",
      PSEUDONYM: "Pseudonym",
      POSTALCODE: "Postal code",
      BUSINESSCATEGORY: "Business category",
      DN: "DN qualifier",
      NAME: "Name"
    },
    ext: {
      subjectAltName: "Subject alternative name",
      issuerAltName: "Issuer alternative name",
      keyUsage: "Key usage",
      extKeyUsage: "Extended key usage",
      basicConstraints: "Basic constraints",
      subjectKeyId: "Subject key identifier",
      authorityKeyId: "Authority key identifier",
      crlDistributionPoints: "CRL distribution points",
      authorityInfoAccess: "Authority information access",
      certificatePolicies: "Certificate policies",
      nameConstraints: "Name constraints",
      policyConstraints: "Policy constraints",
      inhibitAnyPolicy: "Inhibit any policy",
      freshestCrl: "Freshest CRL",
      sctList: "Signed certificate timestamps",
      ctPoison: "CT precertificate poison",
      tlsFeature: "TLS feature",
      netscapeCertType: "Netscape certificate type",
      netscapeComment: "Netscape comment"
    },
    kind: {
      dns: "DNS name",
      ip: "IP address",
      email: "Email",
      uri: "URI",
      dirName: "Directory name",
      rid: "Registered ID",
      otherName: "Other name",
      ca: "Certificate authority",
      pathLen: "Max path length",
      keyId: "Key ID",
      serial: "Issuer serial",
      ocsp: "OCSP responder",
      caIssuers: "CA issuers",
      access: "Access location",
      policy: "Policy",
      cps: "CPS",
      notice: "User notice",
      permitted: "Permitted",
      excluded: "Excluded",
      ctPoison: "Present",
      text: "Text",
      hex: "Raw value"
    },
    keyUsage: {
      digitalSignature: "Digital signature",
      nonRepudiation: "Non-repudiation",
      keyEncipherment: "Key encipherment",
      dataEncipherment: "Data encipherment",
      keyAgreement: "Key agreement",
      keyCertSign: "Certificate signing",
      cRLSign: "CRL signing",
      encipherOnly: "Encipher only",
      decipherOnly: "Decipher only"
    },
    eku: {
      serverAuth: "TLS web server authentication",
      clientAuth: "TLS web client authentication",
      codeSigning: "Code signing",
      emailProtection: "Email protection",
      ipsecEndSystem: "IPsec end system",
      ipsecTunnel: "IPsec tunnel",
      ipsecUser: "IPsec user",
      timeStamping: "Time stamping",
      ocspSigning: "OCSP signing",
      ipsecIke: "IPsec IKE",
      anyExtendedKeyUsage: "Any purpose",
      smartcardLogon: "Smart card logon",
      documentSigning: "Document signing"
    },
    policy: {
      anyPolicy: "Any policy",
      ev: "Extended validation (EV)",
      dv: "Domain validated (DV)",
      ov: "Organization validated (OV)",
      iv: "Individual validated (IV)"
    }
  },
  importCa: {
    title: "Import CA",
    subtitle: "Upload an existing CA certificate and its private key",
    cert: "Certificate file",
    key: "Private key file",
    choose: "Choose .pem",
    replace: "Replace",
    comment: "Comment",
    certMissing: "Choose a certificate file",
    keyMissing: "Choose a private key file",
    commentRequired: "Comment is required",
    progress: "Importing",
    done: "CA imported",
    failed: "Import failed",
    submit: "Import"
  },
  selectCa: {
    placeholder: "Select a CA",
    failed: "Failed to load CAs",
    noSubCa: "Cannot issue sub-CAs"
  },
  groups: {
    intro:
      "Put users into groups and grant a role to a whole group. Members are added here, or taken over from a sign-in provider.",
    create: "New group",
    edit: "Edit group",
    search: "Search groups…",
    empty: "No groups yet.",
    noMatch: "No groups match.",
    loadFailed: "Could not load the groups",
    name: "Name",
    description: "Description",
    role: "Grants role",
    noRole: "None",
    roleHint:
      "The highest of a user's own role and the roles of their groups counts. Members whose role changes have to sign in again.",
    mappings: "Linked provider groups",
    mappingsHint:
      "Users in these groups join when they sign in with that provider, and leave at the next sign-in once they are no longer in them.",
    noProviders:
      "There are no sign-in providers yet. Add one in the system settings.",
    moreMappings: "and {n} more",
    provider: "Provider",
    external: "Name of the group at the provider",
    externalPlaceholder: "e.g. /pki-admins",
    addMapping: "Link a group",
    removeMapping: "Remove link",
    syncOff:
      "Group sync is turned off for {names}. Turn it on under Sign-in providers in the system settings, or the links have no effect.",
    superadminWarning:
      "Every member of this group will have full control of CertVault.",
    superadminLinked:
      "Whoever manages these groups at the provider can make anyone a superadmin of CertVault. Only link groups you trust.",
    created: "Group created",
    updated: "Group updated",
    saveFailed: "Group not saved",
    delete: "Delete group",
    deleteMessage: "Delete the group “{name}”? Its users are not deleted.",
    deleteWithRole:
      "Delete the group “{name}”? Its users are not deleted, but lose the role it grants ({role}).",
    deleted: "Group deleted",
    deleteFailed: "Group not deleted",
    members: "Members",
    memberCount: "Members: {n}",
    membersLoading: "Loading members",
    membersFailed: "Could not load the members",
    noMembers: "No members yet.",
    addMembers: "Add members",
    addHint: "Users whose role changes have to sign in again.",
    choose: "Choose users",
    add: "Add",
    from: "from {name}",
    removeMember: "Remove from group",
    synced: "Comes from a sign-in provider, remove the user there",
    memberAdded: "Members added",
    memberRemoved: "Member removed",
    memberFailed: "Members not changed"
  },
  users: {
    throughGroup: "Through a group, own role: {role}",
    total: "{n} users",
    create: "New user",
    import: "Import CSV",
    deleteSelected: "Delete",
    updateRoles: "Change role",
    searchPlaceholder: "Search username, name or email…",
    fetchFailed: "Failed to load users",
    empty: "No users match.",
    col: {
      username: "Username",
      displayName: "Display name",
      email: "Email",
      role: "Role"
    },
    editHint: "Click a name or email to edit it",
    manageSessions: "Sessions",
    resetPassword: "Reset password",
    nameEmpty: "Display name cannot be empty",
    emailEmpty: "Email cannot be empty",
    nameProgress: "Updating display name",
    nameDone: "Display name updated",
    nameFailed: "Failed to update display name",
    emailProgress: "Updating email",
    emailDone: "Email updated",
    emailFailed: "Failed to update email",
    emailUnconfirmed: "Unconfirmed",
    confirmEmail: {
      title: "Confirm email",
      message:
        "Confirm that {email} belongs to {name}? An external account with this address can then sign in to the account.",
      done: "Email confirmed"
    },
    del: {
      header: "Delete users",
      message: "Delete {n} selected users? This cannot be undone.",
      progress: "Deleting users",
      done: "Users deleted",
      failed: "Failed to delete users"
    }
  },
  createUser: {
    title: "New user",
    subtitle: "Create a single account",
    usernameHint: "Used to sign in. Cannot be changed later. No spaces.",
    password: "Initial password",
    passwordHint: "Share it with the user over a secure channel.",
    progress: "Creating user",
    done: "User {name} created",
    failed: "Failed to create user",
    submit: "Create user",
    superadminWarn:
      "Superadmins have full control, including users, audit logs and private key exports."
  },
  createUsers: {
    title: "Import users",
    subtitle: "Import accounts from CSV files",
    tipsTitle: "CSV format",
    tip1: "UTF-8 encoded, no header row.",
    tip2: "Exactly 5 columns: username, display name, email, password, role.",
    tip3: "Role is user, admin or superadmin.",
    tip4: "Rows are de-duplicated by username and email.",
    append: "Add CSV file",
    clear: "Clear all",
    loaded: "{n} users loaded",
    parseFailed: "Could not read the CSV file",
    empty: "Add a CSV file to preview accounts here.",
    remove: "Remove",
    progress: "Creating users",
    done: "Users created",
    failed: "Failed to create users",
    submit: "Create {n} users"
  },
  roles: {
    title: "Change role",
    subtitle: "Applies to {n} selected users",
    label: "New role",
    raised:
      "A group grants a higher role to some of them ({n}); that role stays in effect.",
    noSuperadmin: "Superadmin roles cannot be changed",
    progress: "Updating roles",
    done: "Roles updated",
    failed: "Failed to update roles"
  },
  resetPasswd: {
    passkeys: "Also remove the user's passkeys",
    passkeysHint: "For a lost device or an account that may be compromised.",
    tokens: "Also revoke the user's API tokens and applications",
    tokensHint:
      "For an account that may be compromised. Scripts and applications using them stop working.",
    hint: "The user is signed out on all devices.",
    title: "Reset password",
    subtitle: "For {name}",
    label: "New password",
    progress: "Updating password",
    done: "Password updated",
    failed: "Failed to update password"
  },
  userSessions: {
    title: "Sessions",
    subtitle: "{name}",
    online: "Online sessions",
    offline: "Last 20 offline sessions"
  },
  binding: {
    caLabel: "Certificate authorities",
    searchCa: "Search CA name or owner…",
    noCa: "You have no CA to manage yet.",
    noCaMatch: "No matching CA.",
    root: "Root CA",
    intermediate: "Intermediate CA",
    state: { revoked: "Revoked", expired: "Expired", disabled: "Disabled" },
    pick: "Choose a CA to manage who can issue from it",
    hint: "Bound users can request SSL certificates from this CA.",
    unusable:
      "This CA cannot issue certificates right now. Its bindings are kept.",
    back: "Back to the CA list",
    caInfo: "CA details",
    show: "Users shown",
    bound: "Bound",
    unbound: "Not bound",
    boundNow: "Bound",
    unboundNow: "Unbound",
    nowBound: "{name} is now bound",
    nowUnbound: "{name} is no longer bound",
    bind: "Bind",
    unbind: "Unbind",
    undo: "Undo",
    selectPage: "Select this page",
    clear: "Clear",
    none: {
      bound: "No users are bound to this CA yet.",
      unbound: "Every user is bound."
    },
    noMatch: {
      bound: "No match among the bound users.",
      unbound: "No match among the users not bound."
    },
    seeUnbound: "Show {n} not bound",
    seeBound: "Show {n} bound",
    clearFilters: "Clear filters",
    unbindHeader: "Unbind users",
    unbindMessage:
      "Unbind {n} users from “{ca}”? They can no longer request certificates from it.",
    unbindDone: "Users unbound: {n}",
    unbindFailed: "Failed to unbind",
    bindDone: "Users bound: {n}",
    bindFailed: "Failed to bind"
  },
  profile: {
    identity: "Identity",
    username: "Username",
    displayName: "Display name",
    email: "Email",
    role: "Role",
    edit: "Edit",
    passwordTitle: "Password",
    passwordHint:
      "Enter a new password and confirm it is you. Your other devices are signed out; API tokens keep working.",
    passwordInitHint:
      "Your account has no password yet. Set one so you can also sign in with it.",
    passwordDone: "Password changed",
    newPassword: "New password",
    setPassword: "Change password",
    passwordRequired: "New password is required",
    editName: "Edit display name",
    editEmail: "Edit email",
    nameRequired: "Display name is required",
    emailRequired: "Email is required",
    emailHint:
      "A superadmin has to confirm the new address before it can link an external account.",
    emailUnconfirmedHint:
      "A superadmin has to confirm this address before it can link an external account.",
    progress: "Updating profile",
    done: "Profile updated",
    failed: "Failed to update profile",
    confirmInit: "Set password",
    oldPassword: "Current password",
    oldRequired: "Current password is required"
  },
  security: {
    onlineTitle: "Active sessions",
    onlineDesc: "Devices signed in right now.",
    offlineTitle: "Sign-in history",
    offlineDesc: "The last 20 ended sessions.",
    activityTitle: "My activity",
    activityDesc:
      "Your own actions, actions by others on your account and certificates, and failed sign-ins to your account. Others are shown by role only."
  },
  passkey: {
    title: "Passkeys",
    desc: "Sign in with your fingerprint, face, device PIN or security key, and use it instead of your password for sensitive actions such as exporting private keys. Biometric data never leaves your device.",
    empty: "No passkeys yet.",
    add: "Add a passkey",
    addSubtitle: "Confirm your identity first",
    name: "Name",
    nameHint: "Leave empty to use the name of your password manager.",
    namePlaceholder: "e.g. My iPhone",
    continue: "Continue",
    recentLogin:
      "Your account has no password yet. You can add a passkey within 10 minutes of signing in; after that, sign in again.",
    added: "Passkey added",
    addFailed: "Could not add the passkey",
    exists:
      "This device or password manager already has a passkey for this account.",
    cancelled: "Cancelled, no passkey was added",
    confirm: "Confirm with a passkey",
    failed: "Passkey verification failed",
    noMethod:
      "This action needs you to confirm your identity. Add a passkey or set a password on the Profile page first.",
    synced: "Synced",
    device: "This device only",
    created: "Added {date}",
    lastUsed: "Last used {date}",
    neverUsed: "Never used",
    rename: "Rename",
    renamed: "Name updated",
    renameFailed: "Could not rename the passkey",
    remove: "Remove passkey",
    removeAction: "Remove",
    removeMessage:
      "You will no longer be able to sign in or confirm actions with “{name}”.",
    removed: "Passkey removed",
    removeFailed: "Could not remove the passkey",
    loadFailed: "Could not load your passkeys",
    unsupported: "This browser does not support passkeys.",
    disabled: "Passkeys are not enabled on this server."
  },
  logo: {
    hint: "An https address, or upload an image of up to 40 KB.",
    upload: "Upload",
    uploaded: "Uploaded image",
    builtIn: "built-in logo",
    remove: "Remove image",
    tooLarge: "The image must not be larger than 40 KB",
    wrongType: "Only PNG, JPEG, WebP and SVG images are supported"
  },
  about: {
    title: "About",
    tagline: "Self-hosted private certificate authority",
    poweredBy: "Built with CertVault",
    version: "Version",
    license: "License",
    docs: "Documentation",
    source: "Source code",
    issues: "Report a problem"
  },
  settings: {
    intro:
      "Changes apply as soon as they are saved, without a restart, and take precedence over environment variables and Helm values.",
    envOnly:
      "The database, keys, server address, CORS origins, sign-in cookie, and whether MCP and the OAuth server run are only read at startup. Change them through environment variables or Helm.",
    loadFailed: "Could not load the system settings",
    unsaved: "Not saved",
    setHere: "Set here",
    updatedBy: "Changed by {name}, {date}",
    useEnv: "Use the environment value: {value}",
    fromEnv: "environment",
    empty: "empty",
    on: "On",
    off: "Off",
    becomes: "becomes",
    unit: "Unit",
    units: { s: "seconds", m: "minutes", h: "hours", d: "days" },
    range: "Enter a value from {min} to {max}",
    pending: "Unsaved changes: {n}",
    discard: "Discard",
    reviewSave: "Review and save",
    review: "Save system settings",
    rpIdWarning:
      "Changing the passkey domain makes every passkey users have added unusable. They will have to add new ones.",
    saved: "System settings applied",
    saveFailed: "Not saved, nothing changed",
    leaveTitle: "Leave this page?",
    leaveMessage: "Changes not saved yet will be lost: {n}.",
    stay: "Keep editing",
    groups: {
      branding: {
        title: "Name and logo",
        desc: "Shown on the sign-in page, in the sidebar and in the browser tab, also to people who are not signed in."
      },
      session: {
        title: "Sign-in and sessions",
        desc: "New lifetimes apply to credentials issued from now on."
      },
      passkey: {
        title: "Passkeys",
        desc: "Sign in with a fingerprint, face or security key."
      },
      ai: {
        title: "AI clients and OAuth",
        desc: "Only has an effect while MCP or the OAuth server is enabled."
      },
      pki: {
        title: "Issuing certificates",
        desc: "Only affects certificates issued from now on."
      },
      audit: {
        title: "Audit log",
        desc: "How long activity is kept and where it is written."
      }
    },
    items: {
      branding_name: {
        label: "Platform name",
        desc: "Up to 40 characters. The name in passkey prompts is set separately under Passkeys below."
      },
      branding_logo: {
        label: "Platform logo",
        desc: "An https address, or upload an image of up to 40 KB, preferably square. Also the icon of the browser tab. Remove it to show the built-in logo."
      },
      auth_jwt_access_token_ttl: {
        label: "Access token lifetime",
        desc: "Renewed automatically by the web UI; rarely needs changing."
      },
      auth_refresh_token_ttl: {
        label: "Stay signed in for",
        desc: "Users sign in again after this long without activity."
      },
      auth_session_retention_days: {
        label: "Days to keep sign-in history",
        desc: "Counted from sign-in, 0 keeps it forever. After shortening it, older records are deleted within an hour and cannot be restored."
      },
      auth_passkey_enabled: {
        label: "Enable passkeys",
        desc: "Passkeys already added are kept while this is off, but cannot be used."
      },
      auth_passkey_rp_id: {
        label: "Domain",
        desc: "Only the domain, e.g. example.com; empty for that of the site address. Changing it makes all existing passkeys unusable."
      },
      auth_passkey_rp_name: {
        label: "Display name",
        desc: "Name of the site in the browser's prompt."
      },
      auth_passkey_origins: {
        label: "Allowed site addresses",
        desc: "Full addresses such as https://cv.example.com, separated by commas; empty for the server address."
      },
      audit_retention_days: {
        label: "Days to keep the audit log",
        desc: "0 keeps it forever. After shortening it, older entries are deleted overnight and cannot be restored."
      },
      audit_stdout: {
        label: "Write to the console",
        desc: "Also print every entry as JSON to standard output, for log collectors."
      },
      pki_base_url: {
        label: "CA certificate address",
        desc: "Written into certificates (AIA) so clients can complete the chain; empty to leave it out."
      },
      pki_crl_base_url: {
        label: "Revocation list address",
        desc: "Written into certificates as the CRL distribution point. Use a lasting http address; empty to leave it out."
      },
      pki_crl_validity: {
        label: "Revocation list validity",
        desc: "Lists are signed again when less than half remains."
      },
      pki_policy_oids: {
        label: "Certificate policy OIDs",
        desc: "Written into SSL certificates, separated by commas; empty to leave them out."
      },
      pki_cps_url: {
        label: "CPS address",
        desc: "Web address of the certification practice statement, may be empty."
      },
      pki_profile_identifier: {
        label: "Apple profile identifier",
        desc: "E.g. com.example.certvault; empty to derive it from the server address. After a change, devices treat new files as a different profile."
      },
      mcp_rate_limit_per_minute: {
        label: "Requests per minute",
        desc: "MCP requests per token on each replica, 0 for no limit."
      },
      mcp_issue_rate_limit_per_minute: {
        label: "Certificates per minute",
        desc: "Issued or renewed through MCP per token, 0 for no limit."
      },
      mcp_privkey_link_ttl: {
        label: "Private key link lifetime",
        desc: "One-time links handed out by AI clients."
      },
      oauth_server_access_token_ttl: {
        label: "Application access token lifetime",
        desc: "Renewed automatically by the application."
      },
      oauth_server_refresh_token_ttl: {
        label: "Application authorization lifetime",
        desc: "An application unused for this long has to be authorized again."
      },
      oauth_server_dcr_enabled: {
        label: "Let clients register themselves (DCR)",
        desc: "Needed when the server has no outbound access."
      },
      oauth_server_cimd_enabled: {
        label: "Read client metadata documents (CIMD)",
        desc: "The server must be able to reach the client's website directly; otherwise turn this off."
      },
      oauth_server_cimd_allowed_hosts: {
        label: "Allowed metadata hosts",
        desc: "Separated by commas, *.example.com for subdomains; empty for any public host."
      }
    }
  },
  oidc: {
    title: "Sign-in providers (OIDC / OAuth2)",
    desc: "Other ways to sign in, shown on the sign-in page. Changes apply as soon as they are saved.",
    empty: "No sign-in providers yet.",
    loadFailed: "Could not load the sign-in providers",
    on: "Enabled",
    off: "Disabled",
    broken: "Not usable",
    replaced: "Replaces environment",
    linked: "Linked accounts: {n}",
    add: "Add provider",
    addSubtitle: "E.g. Keycloak, Authentik or GitHub",
    edit: "Edit provider",
    envNote:
      "This one comes from environment variables or Helm. Once saved, the values here are used instead; you can go back at any time.",
    secDisplay: "Sign-in button",
    secClient: "Client",
    secEndpoints: "Endpoints",
    name: "Display name",
    namePlaceholder: "e.g. Campus login",
    id: "Identifier",
    idHint: "Part of the redirect address, cannot be changed later.",
    idInvalid:
      "Lower case letters, digits, - and _ only, starting with a letter or digit",
    logo: "Logo",
    redirect: "Redirect address, to be registered at the provider",
    clientId: "Client ID",
    clientSecret: "Client secret",
    secretKept: "Unchanged",
    secretHint: "Leave empty to keep the current one.",
    scopes: "Scopes",
    scopesHint: "Separated by commas. OIDC with openid, else plain OAuth2.",
    authMethod: "Client authentication",
    issuer: "Issuer",
    issuerHint: "For OIDC providers, the endpoints below can be read from it.",
    discover: "Read endpoints",
    discovered: "Endpoints read. Check them, then save.",
    discoverFailed: "Could not read the endpoints",
    authorizationUri: "Authorization endpoint",
    tokenUri: "Token endpoint",
    userInfoUri: "User info endpoint",
    jwkSetUri: "Key set address (JWKS)",
    attribute: "User identifier field",
    attributeHint: "Usually left empty.",
    enabled: "Enabled",
    enabledHint: "While disabled, the sign-in page does not offer it.",
    secGroups: "Groups",
    groupSync: "Sync groups on sign-in",
    groupSyncHint:
      "Each sign-in updates the user's memberships with the groups the provider sends. Link them on the Groups page.",
    groupClaim: "Group claim",
    groupClaimHint:
      "Where the provider sends the groups. Use dots for nested ones, such as realm_access.roles.",
    groupAutoCreate: "Create groups automatically",
    groupAutoCreateHint:
      "Adds a group for each one that is not linked yet. New groups grant no role.",
    groupSyncOff:
      "When you save, members synced from this provider leave their groups and lose the roles these grant.",
    trust:
      "Only add providers you trust: a verified email address from it that matches an existing account signs in to that account.",
    saved: "Sign-in provider applied",
    saveFailed: "Not saved",
    delete: "Delete provider",
    deleteMessage:
      "Nobody can sign in with it any more, and its links to accounts are removed ({n}). The accounts stay; users without a password or passkey need an administrator to reset their password.",
    deleted: "Provider deleted",
    deleteFailed: "That did not work",
    restore: "Go back to the environment",
    restoreAction: "Go back",
    restoreMessage:
      "The changes made here are dropped, and the configuration from environment variables or Helm is used again.",
    restored: "Using the environment configuration again"
  },
  integrations: {
    tokensTitle: "API tokens",
    tokensDesc:
      "Personal access tokens for the CertVault CLI, automation and AI clients. Send them in"
  },
  oauth: {
    pageTitle: "Authorize application",
    loading: "Loading the request",
    wants: "“{name}” wants to access your {app} account",
    official: "Official CertVault app",
    unverified: "Unverified application",
    account: "Your account",
    source: "From",
    sendsTo: "Returns to",
    requested: "Requested",
    localWarning:
      "The result goes to a program on this computer. Only agree if you just started connecting from here.",
    deviceWarning:
      "Make sure the terminal is yours and the IP address and time match. If someone sent you this code, deny the request.",
    permissions: "Allow this application to",
    groups: {
      read: "Read",
      write: "Issue and change",
      keys: "Private keys",
      admin: "Administer"
    },
    groupDesc: {
      read: "See certificates and CAs, and decode certificates",
      write: "Issue or change certificates in your name",
      keys: "AI clients can only create one-time download links and never get the key itself; the CLI still needs your password to export one",
      admin: "Manage CAs and users with your admin role"
    },
    pickOne: "Choose at least one permission.",
    approve: "Allow ({n} permissions)",
    deny: "Deny",
    revokeNote: "You can revoke this at any time in API & integrations.",
    failed: "Authorization failed",
    doneTitle: "Authorized",
    doneBody:
      "Returning to the application. If nothing happens, close this page and go back to it.",
    deniedTitle: "Denied",
    deniedBody: "The application got no access. You can close this page.",
    goneTitle: "Request no longer valid",
    goneBody:
      "This request does not exist, has expired, or was already answered. Start connecting again from the application.",
    errors: {
      title: "This request cannot be handled",
      client:
        "The application is not recognised: its details cannot be loaded, or its registration was cleaned up. Remove this server in the application and add it again.",
      redirect:
        "The application asked to return to an address it did not register. The request was stopped for your safety.",
      other:
        "The application sent an incomplete or invalid request. Try again from there."
    },
    device: {
      title: "Connect a device",
      desc: "Enter the code the CertVault CLI shows in your terminal.",
      code: "Device code",
      hint: "Only enter a code from your own terminal, never one that someone sent you.",
      continue: "Continue",
      incomplete: "Enter all 8 letters",
      unknown:
        "The code is wrong or has expired; start signing in again in the terminal",
      tooMany: "Too many wrong codes, try again in a few minutes",
      doneBody:
        "The terminal finishes signing in within a few seconds. You can close this page."
    },
    apps: {
      title: "Authorized applications",
      desc: "AI clients and the CertVault CLI signed in with OAuth. Revoking takes effect at once; the application then has to be authorized again.",
      allDesc:
        "Applications every user authorized with OAuth. Revoking takes effect at once.",
      app: "Application",
      authorized: "Authorized",
      search: "Search application or owner…",
      empty: "No application is authorized yet.",
      revoke: "Revoke",
      revokeHeader: "Revoke access",
      revokeMessage:
        "Revoke the access of “{name}”? It is disconnected at once.",
      revokeProgress: "Revoking",
      revokeDone: "Access revoked",
      revokeFailed: "Failed to revoke",
      fetchFailed: "Failed to load authorized applications"
    }
  },
  mcp: {
    mode: "How to sign in",
    modes: { oauth: "Sign in with OAuth (recommended)", token: "API token" },
    oauthHint:
      "The configuration contains no secret. On first use the client opens your browser, where you sign in and choose what it may do.",
    login: {
      opencode:
        "Then run opencode mcp auth certvault, or enter /mcps in OpenCode and select it to sign in.",
      codex: "Then run codex mcp login certvault.",
      claudeCode:
        "Then enter /mcp in Claude Code and select certvault to sign in.",
      claudeDesktop:
        "Restart Claude Desktop; your browser opens the consent page.",
      cursor: "Then sign in from Cursor's MCP settings.",
      vscode: "Then start the server and follow the prompt to sign in."
    },
    title: "Connect AI clients",
    desc: "With MCP (Model Context Protocol), AI clients such as OpenCode, Codex, Claude and Cursor can look up and issue your certificates in plain language.",
    loading: "Loading the MCP configuration",
    loadFailed: "The MCP configuration could not be loaded.",
    offTitle: "MCP is not enabled on this server",
    offBody: "Ask an administrator to turn it on:",
    endpoint: "MCP endpoint",
    copied: "Copied",
    modernNote:
      "This server speaks the MCP 2026-07-28 revision; the client must support it.",
    tokenHint:
      "AI clients connect with an API token. Create a read-only one (with the MCP permission, valid for 90 days) in one click; to issue certificates, edit its permissions in the token list below.",
    createToken: "Create MCP token",
    tokenCreated: "MCP token created and filled into the configuration below",
    tokenFailed: "The MCP token could not be created",
    tokenOnce:
      "The token is shown only once: copy the configuration below now.",
    tokenExpires: "Valid until {date}.",
    client: "AI client",
    clients: {
      opencode: "OpenCode",
      codex: "Codex",
      claudeCode: "Claude Code",
      claudeDesktop: "Claude Desktop",
      cursor: "Cursor",
      vscode: "VS Code"
    },
    where: {
      opencode:
        "Add to opencode.json (in the project, or globally in ~/.config/opencode/opencode.json):",
      codex:
        "Add to ~/.codex/config.toml (shared by the Codex CLI, IDE extension and desktop app):",
      claudeCode: "Run in a terminal:",
      claudeDesktop:
        "Add to claude_desktop_config.json (Settings > Developer > Edit Config); needs Node.js:",
      cursor: "Add to ~/.cursor/mcp.json (or the project's .cursor/mcp.json):",
      vscode: 'Add to .vscode/mcp.json, or use "MCP: Add Server":'
    },
    snippetLabel: "{client} configuration",
    placeholderNote:
      "Replace <token> with an API token that has the MCP permission, or create one above first.",
    safetyPermissions:
      "The AI can only do what you allow: with read permissions only, it cannot issue or change certificates.",
    safetyKeys:
      "Private keys are never sent to the AI. When you need one, the AI gives you a one-time link to download it yourself, signed in, within {minutes} minutes.",
    safetyAudit:
      "Every certificate the AI issues, renews or changes is in the audit log, with the client it came from."
  },
  messages: {
    all: "All messages",
    allDesc:
      "Select a message to go to the page where you can deal with it. Kept for 90 days, CLI requests for 30 days.",
    filterAll: "All",
    filterUnread: "Unread",
    anyCategory: "All types",
    category: "Type of message",
    categories: {
      REQUEST: "Requests",
      EXPIRY: "Expiry",
      ACCOUNT: "Account security",
      CA: "CA changes",
      ANNOUNCEMENT: "Announcements"
    },
    bell: "Messages, {n} unread",
    bellNone: "Messages, none unread",
    unread: "Unread",
    readAll: "Mark all as read",
    markRead: "Mark as read",
    remove: "Delete message",
    viewAll: "View all",
    loading: "Loading messages",
    empty: "No messages yet.",
    emptyFilter: "No messages match the filter.",
    loadFailed: "Could not load the messages",
    failed: "That did not work",
    more: "Show more",
    less: "Show less",
    cliTitle: "The CLI asks for the private key of {name}",
    crossTitle: "{by} asks to cross-sign {subject}",
    crossDetail: "Signed by {issuer} · valid for {days} days",
    cliTitleMany:
      "The CLI asks for the private keys of {n} certificates, {name} among them",
    byUser: "Done by {by}",
    fromIp: "IP address {ip}",
    notYou:
      "If this was not you, change your password and check your sessions now.",
    kinds: {
      CROSS_APPROVED: "{by} approved the cross-signing of {subject}",
      CROSS_REJECTED: "{by} rejected the cross-signing of {subject}",
      CROSS_WITHDRAWN:
        "{by} withdrew the approval for the cross-signing of {subject}",
      SSL_EXPIRING: "The SSL certificate {name} expires soon",
      SSL_EXPIRED: "The SSL certificate {name} has expired",
      CA_EXPIRING: "The CA “{name}” expires soon",
      CA_EXPIRED: "The CA “{name}” has expired",
      TOKEN_EXPIRING: "The API token “{name}” expires soon",
      PASSWORD_CHANGED: "Your password was changed",
      PASSWORD_RESET: "An administrator reset your password",
      PASSWORD_RESET_PASSKEYS:
        "An administrator reset your password and removed your passkeys",
      PASSKEY_ADDED: "The passkey “{name}” was added",
      PASSKEY_REMOVED: "The passkey “{name}” was removed",
      PASSKEYS_REMOVED: "An administrator removed all your passkeys",
      ROLE_CHANGED: "Your role changed from {from} to {to}",
      APP_AUTHORIZED: "{name} was given access to your account",
      SESSION_REUSED: "A session was ended because of unusual activity",
      APP_REUSED:
        "The access of {name} was revoked because of unusual activity",
      CA_BOUND: "You can now use the CA “{name}”",
      CA_UNBOUND: "You can no longer use the CA “{name}”",
      CA_DISABLED: "The CA “{name}” was disabled",
      CA_ENABLED: "The CA “{name}” was enabled again",
      CA_REVOKED: "The CA “{name}” was revoked"
    },
    details: {
      until: "Valid until {date}",
      expiredAt: "Expired on {date}",
      SESSION_REUSED:
        "Sign-in credentials that were already replaced were used again. Someone may have stolen them.",
      APP_REUSED:
        "Credentials that were already replaced were used again. Someone may have stolen them. Authorize the application again if you need it.",
      CA_DISABLED:
        "It cannot issue or renew certificates while it is disabled.",
      CA_REVOKED:
        "Certificates it issued are no longer trusted. Request new ones from another CA."
    },
    announce: "New announcement",
    announceDesc: "Every user receives it",
    announceTitle: "Title",
    announceBody: "Text",
    announceSend: "Send",
    announced: "Announcement sent",
    announceFailed: "Could not send the announcement",
    withdraw: "Withdraw announcement",
    withdrawMessage: "It is deleted from the messages of every user.",
    withdrawn: "Announcement withdrawn"
  },
  cli: {
    pending: "Waiting for you",
    intro:
      "The CertVault CLI asks here before it exports a private key. Only you can answer the requests made with your account.",
    loading: "Loading requests",
    nonePending: "No request is waiting.",
    review: "Review",
    history: "Last 30 days",
    historyDesc:
      "Requests that were answered, cancelled or not answered in time.",
    empty: "No requests yet.",
    details: "Details",
    loadFailed: "Could not load the requests",
    notFound: "Request not found",
    failed: "Could not answer the request",
    dlgTitle: "Export private keys",
    dlgSubtitle: "The CertVault CLI is asking for your approval",
    code: "Code",
    codeHint: "Approve only if your terminal shows the same code.",
    certificates: "Certificates ({n})",
    colCertificates: "Certificates",
    validUntil: "until {date}",
    host: "Computer",
    ip: "IP address",
    signIn: "Signed in with",
    signInKind: { TOKEN: "API token", OAUTH: "Browser" },
    version: "CLI version",
    createdAt: "Requested",
    timeLeft: "Time left",
    statusLabel: "Status",
    warning:
      "If you did not start this yourself, reject it. The computer name and version are reported by the CLI and are not verified.",
    approve: "Approve",
    reject: "Reject",
    approved: "Approved, the CLI can now collect the private keys",
    rejected: "Request rejected",
    status: {
      PENDING: "Waiting",
      APPROVED: "Approved, not collected",
      REJECTED: "Rejected",
      COLLECTED: "Exported",
      CANCELLED: "Cancelled",
      EXPIRED: "Expired"
    }
  },
  privkeyLink: {
    title: "Download private key",
    desc: "An AI client created a one-time link for you. The key can be downloaded once; the link stops working right after.",
    loading: "Checking the link",
    certificate: "Certificate",
    algorithm: "Algorithm",
    validUntil: "Certificate valid until",
    linkExpires: "Link valid until",
    format: "Format",
    pem: "PEM private key (.key)",
    pfx: "PFX (PKCS#12)",
    pfxPassword: "PFX password",
    pfxPasswordHint: "Protects the PFX file; it is asked for when importing.",
    pfxPasswordRequired: "Set a PFX password",
    download: "Download key",
    downloadPfx: "Download PFX",
    downloading: "Downloading the private key",
    done: "Private key downloaded",
    doneTitle: "Private key downloaded",
    doneBody:
      "This link no longer works. Keep the key file safe, and do not send it to an AI or anyone else.",
    failed: "The private key could not be downloaded",
    invalidTitle: "Invalid link",
    usedTitle: "Link already used",
    expiredTitle: "Link expired",
    invalidBody:
      "This link does not exist, or belongs to another account than the one signed in.",
    usedBody:
      "Each link downloads the key once. To download it again, ask the AI for a new link, or export it from the certificate list.",
    expiredBody:
      "Ask the AI for a new link, or export the key from the certificate list.",
    toCerts: "Go to SSL certificates",
    warning: "Do not paste private keys into an AI conversation."
  },
  sessions: {
    loginTime: "Signed in",
    ip: "IP address",
    platform: "Platform",
    browser: "Browser",
    current: "This device",
    signOutSelected: "Sign out selected",
    signOutAll: "Sign out all",
    selHeader: "Sign out sessions",
    selMessage: "Sign out the selected sessions?",
    allHeader: "Sign out everywhere",
    allMessage: "Sign out every session, including this one?",
    progress: "Signing out",
    done: "Sessions signed out",
    doneAll: "Signed out everywhere, please sign in again",
    failed: "Failed to sign out",
    fetchOnlineFailed: "Failed to load active sessions",
    fetchOfflineFailed: "Failed to load sign-in history",
    empty: "No sessions."
  },
  tokens: {
    unattendedNote:
      "This token exports the private keys of your own certificates without asking. Confirm your identity, and use it only for automation; it expires within one year.",
    edit: "Edit",
    editTitle: "Edit API token",
    editNote:
      "The token value stays the same, so nothing using it needs updating. New permissions apply at once.",
    editExpiryHint: "Extend or shorten the lifetime, counted from now.",
    saved: "Token updated",
    saveFailed: "Failed to update token",
    rotate: "Rotate",
    rotateTitle: "Rotate API token",
    rotateNote:
      "A new token value is generated and the old one stops working immediately; update anything that uses it. The name and permissions stay the same.",
    rotateReset: "The lifetime restarts with its original duration",
    rotatedTitle: "Token rotated",
    rotateFailed: "Failed to rotate token",
    rotatedAt: "Rotated {date}",
    expKeep: "Keep the current expiry",
    expReset: "Reset to the original lifetime",
    expCustom: "Custom date and time…",
    expCustomLabel: "Expiry time",
    expCustomRequired: "Choose an expiry time",
    expiresOn: "Expires {date}",
    neverExpires: "Never expires",
    scopeAll: "All",
    scopeSome: "{n} selected",
    listSep: ", ",
    keysShort: "keys",
    permHint:
      "Select none to keep everything in this scope; select some to allow only those. Locked items are granted only when selected.",
    explicitHint: "Granted only when selected, not part of All",
    perm: {
      profile_read: "Profile",
      ssl_read: "View SSL certificates",
      ca_read: "View CA certificates",
      audit_read: "My audit log",
      mcp: "Connect AI clients (MCP)",
      ssl_issue: "Issue SSL certificates",
      ssl_renew: "Renew SSL certificates",
      ssl_comment: "Edit SSL comments",
      ssl_revoke: "Revoke SSL certificates",
      ssl_delete: "Delete SSL certificates",
      ssl_privkey: "Export SSL private keys",
      ssl_privkey_unattended: "Export SSL private keys without a password",
      tools: "Certificate tools",
      ca_view: "View managed CAs",
      ca_manage: "Manage CAs",
      ca_revoke: "Revoke and delete CAs",
      ca_privkey: "Export CA private keys",
      ca_cross: "Cross-sign CAs",
      binding: "CA binding",
      users_manage: "User management",
      sessions_manage: "Session management",
      audit_all: "Site-wide audit log"
    },
    permDesc: {
      profile_read: "Read account information",
      ssl_read: "List certificates, download certificates and chains",
      ca_read: "List bound CAs, download CA certificates",
      audit_read: "Read your own activity",
      mcp: "Let AI clients act for you through MCP; what they can do still depends on the other permissions, and private keys never pass through the AI",
      ssl_issue: "Request new certificates from bound CAs",
      ssl_renew: "Renew certificates, optionally revoking the old version",
      ssl_comment: "Change certificate comments",
      ssl_revoke: "Put certificates on the CRL",
      ssl_delete: "Delete certificates, optionally revoking them",
      ssl_privkey:
        "Download private keys, PFX or Apple profiles with keys (account password still required)",
      ssl_privkey_unattended:
        "For CI and scheduled jobs: private keys of your own certificates only, every export is recorded",
      tools: "Analyze, inspect and convert; nothing is stored",
      ca_view: "List the CAs you manage and their certificate counts",
      ca_manage:
        "Create, import and renew CAs, edit comments, enable or disable",
      ca_revoke: "Revoke intermediate CAs, delete CAs",
      ca_privkey: "Download CA private keys (account password still required)",
      ca_cross:
        "Cross-sign CAs, answer requests, revoke cross certificates (account password still required)",
      binding: "List users, bind or unbind CAs",
      users_manage: "Create, modify and delete users and roles",
      sessions_manage: "View and end any user's sessions",
      audit_all: "Read and export everyone's audit log"
    },
    newToken: "New token",
    empty: "No API tokens. Create one to use the CertVault CLI or automation.",
    name: "Name",
    token: "Token",
    scopes: "Scopes",
    status: "Status",
    created: "Created",
    expires: "Expires",
    lastUsed: "Last used",
    revoke: "Revoke",
    active: "Active",
    revoked: "Revoked",
    expired: "Expired",
    revokeHeader: "Revoke API token",
    revokeMessage:
      'Revoke "{name}"? Anything using it will stop working immediately.',
    revokeProgress: "Revoking",
    revokeDone: "Token revoked",
    revokeFailed: "Failed to revoke token",
    fetchFailed: "Failed to load API tokens",
    dlgTitle: "New API token",
    dlgSubtitle: "For scripts, CI and the CertVault CLI",
    namePlaceholder: "e.g. CI pipeline",
    scopeRead: "Read-only access (GET requests)",
    scopeWrite: "Create, modify and delete resources",
    scopeAdmin: "Use your admin privileges",
    expiration: "Expiration",
    exp7: "7 days",
    exp30: "30 days",
    exp90: "90 days",
    exp365: "1 year",
    exp0: "No expiration",
    nameRequired: "Token name is required",
    scopeRequired: "Select at least one scope",
    createFailed: "Failed to create token",
    createdTitle: "Token created",
    createdNotice: "Copy it now. It will not be shown again.",
    create: "Create token"
  },
  tools: {
    inspecting: "Inspecting",
    inspectTitle: "Inspect",
    inspectDesc:
      "Paste or choose a certificate, certificate chain, private key (PEM or DER) or a PFX package. The type is detected automatically. Nothing is stored.",
    pastePlaceholder:
      "Paste a certificate, a certificate chain (several PEM blocks) or a private key. Choose a file for PFX.",
    binaryLoaded: "Binary file loaded: {name}",
    detect: {
      looksLike: "Looks like {type}",
      detected: "Detected",
      cert: "a certificate",
      chain: "a certificate chain ({n} certificates)",
      key: "a private key",
      pfx: "a PFX / PKCS#12 package",
      binary: "a binary (DER) file"
    },
    chooseFile: "Choose file",
    inspect: "Inspect",
    clear: "Clear",
    inputEmpty: "Paste a PEM block or choose a file first",
    inspectFailed: "Failed to parse",
    result: "Result",
    pfx: {
      password: "Password for {name}",
      passwordHint:
        "This PFX file is password protected. The password is only used to open it and is not stored.",
      wrongPassword: "Wrong password, try again",
      summary: "PFX package",
      certs: "Certificates",
      keys: "Private keys",
      keyN: "Private key {n}",
      protection: "Protection",
      unencrypted: "Not encrypted",
      mac: "Integrity: HMAC-{alg}, {n} iterations",
      noMac: "No integrity check",
      legacy:
        "This file uses outdated protection (RC2, RC4, 3DES or SHA-1). Re-export it with AES-256 and SHA-256 when you can.",
      unprotected:
        "The private key in this file is neither encrypted nor integrity protected.",
      pairs: "Pairs with {name}",
      noPair: "No matching certificate"
    },
    chain: {
      paths: "Available chains",
      pathsHint:
        "A CA is cross-signed, so this certificate validates up to {n} roots. Choose a root to see its chain.",
      statusTrusted:
        "Trusted chain: every signature verifies up to a root in the system trust store",
      trusted: "System trusted",
      addedFromStore: "From system trust store",
      fromStore: "Completed from the system trust store",
      storeCount: "{n} completed from the system trust store",
      legendTrusted: "Trusted by the system",
      legendStore: "Completed from the trust store",
      legendBroken: "Signature mismatch",
      statusPlatform:
        "Complete chain: every signature verifies up to a root CA on this platform",
      platformCa: "{app} CA",
      addedFromPlatform: "From {app}",
      fromPlatform: "Completed from the CAs on this platform",
      platformCount: "{n} completed from {app}",
      platformNote: "Managed on this platform as “{name}”",
      platformHidden: "A CA on this platform that you cannot access",
      platformDisabled: "Disabled",
      legendPlatform: "{app} CA",
      legendPlatformLink: "Completed from {app}",
      hierarchy: "Certificate hierarchy",
      statusComplete:
        "Complete chain: every signature verifies up to a self-signed root",
      statusIncomplete:
        "Incomplete chain: the issuer of the top certificate is missing",
      statusBroken: "Broken chain: a signature does not match its issuer",
      count: "{n} certificates in the chain",
      unrelatedCount: "{n} not part of the chain",
      duplicates: "{n} duplicates ignored",
      root: "Root CA",
      intermediate: "Intermediate CA",
      leaf: "End entity",
      unrelated: "Not in the chain",
      unrelatedHint:
        "These certificates neither issued nor were issued by the chain above.",
      until: "Expires {date}",
      expired: "Expired",
      notYetValid: "Not yet valid",
      badSignature: "Signature invalid",
      issuerMissing: "Issuer not provided",
      position: "Certificate #{n} in the input",
      details: "Details of {name}"
    },
    convertTitle: "Convert",
    convertDesc:
      "Convert between PEM, DER and PKCS#12 (PFX). The private key is optional.",
    mode: "Conversion",
    pemToPfx: "PEM → PFX",
    pemToDer: "PEM → DER",
    derToPem: "DER → PEM",
    certFile: "Certificate",
    keyFile: "Private key (optional)",
    choose: "Click to choose a file",
    pfxPassword: "PFX password",
    pfxPasswordHint: "Protects the PFX file. Leave empty for no password.",
    convert: "Convert and download",
    certMissing: "Choose a certificate file",
    converting: "Converting",
    converted: "Converted, files downloaded",
    convertFailed: "Conversion failed"
  },
  sessionsAdmin: {
    sessionsTitle: "Sign-in records",
    sessionsDesc:
      "Sign-ins of every user. End a single session, or sign a user out everywhere. Ended sessions are deleted after the number of days set on the server.",
    tokensTitle: "API tokens",
    tokensDesc:
      "Tokens of every user. Revoke a token to cut off its access at once.",
    user: "User",
    searchUser: "Search user, IP or region…",
    searchToken: "Search name, prefix or owner…",
    statusAll: "All",
    statusOnline: "Online",
    statusOffline: "Offline",
    online: "Online",
    offline: "Signed out",
    signOut: "Sign out user",
    endSession: "End session",
    endSessionHeader: "End session",
    endSessionMessage:
      "End this session of {name}? Other sessions of the user stay signed in.",
    endSessionDone: "Session ended",
    signOutHeader: "Sign out user",
    signOutMessage: "Sign out every session of {name}?",
    signOutProgress: "Signing out",
    signOutDone: "User signed out",
    signOutFailed: "Failed to sign out",
    fetchSessionsFailed: "Failed to load sign-in records",
    fetchTokensFailed: "Failed to load API tokens",
    owner: "Owner",
    total: "{n} total"
  },
  audit: {
    title: "Audit log",
    desc: "Every change, private key export and sign-in event. Entries cannot be edited or deleted.",
    refresh: "Refresh",
    total: "{n} entries",
    empty: "No entries match the filters.",
    fetchFailed: "Failed to load the audit log",
    range: "Time range",
    rangeCustom: "Custom range",
    rangePlaceholder: "Pick dates",
    ranges: {
      d1: "24 hours",
      d7: "7 days",
      d30: "30 days",
      d180: "180 days"
    },
    actor: "Actor",
    actorPlaceholder: "Actor username",
    ip: "IP prefix",
    keyword: "Target name or ID",
    category: "Category",
    anyCategory: "Any category",
    action: "Action",
    anyAction: "Any action",
    risk: "Risk",
    anyRisk: "Any risk",
    result: "Result",
    anyResult: "Any result",
    anyClient: "Any client",
    success: "Succeeded",
    failed: "Failed",
    clearFilters: "Clear filters",
    filterBy: "Filter by {value}",
    time: "Time",
    target: "Target",
    client: "Client",
    details: "Entry details",
    close: "Close",
    export: "Export",
    exportCsv: "Export CSV",
    exportJson: "Export JSON",
    exporting: "Exporting the audit log",
    exported: "Audit log exported",
    exportFailed: "Export failed",
    exportHint:
      "Exports use the current filters, newest first, up to 100,000 entries. The export itself is recorded.",
    message: "Reason",
    code: "Result code",
    session: "Session",
    apiToken: "API token",
    userAgent: "User agent",
    subject: "Affected user",
    detail: "Details",
    unknownActor: "Unknown",
    you: "You",
    someone: "A {role}",
    anonymous: "Unknown visitor",
    count: "{n} attempts",
    riskLevels: {
      NORMAL: "Normal",
      SENSITIVE: "Sensitive",
      HIGH: "High"
    },
    categories: {
      AUTH: "Authentication",
      SSL: "SSL certificates",
      CA: "CA certificates",
      USER: "Users",
      SESSION: "Sessions",
      TOKEN: "API tokens",
      AUDIT: "Audit",
      SYSTEM: "System settings"
    },
    clients: {
      WEB: "Web",
      CLI: "CLI",
      API: "API token",
      MCP: "AI client (MCP)",
      SYSTEM: "System"
    },
    targetTypes: {
      SSL: "SSL certificate",
      CA: "CA",
      USER: "User",
      SESSION: "Session",
      TOKEN: "API token",
      APP: "Authorized application",
      GROUP: "Group"
    },
    actions: {
      LOGIN: "Signed in",
      LOGIN_FAILED: "Sign-in failed",
      LOGOUT: "Signed out",
      REFRESH_REUSE: "Refresh token reused",
      REFRESH_REJECTED: "Refresh token rejected",
      SSL_ISSUE: "Issued SSL certificate",
      SSL_RENEW: "Renewed SSL certificate",
      SSL_COMMENT: "Renamed SSL certificate",
      SSL_DELETE: "Deleted SSL certificate",
      SSL_REVOKE: "Revoked SSL certificate",
      SSL_PRIVKEY_EXPORT: "Exported SSL private key",
      SSL_PRIVKEY_LINK: "Created a private key download link",
      SSL_PRIVKEY_REQUEST: "Asked for a private key",
      SSL_PRIVKEY_APPROVE: "Approved a private key export",
      SSL_PRIVKEY_REJECT: "Rejected a private key export",
      CA_CREATE: "Created CA",
      CA_RENEW: "Renewed CA",
      CA_IMPORT: "Imported CA",
      CA_COMMENT: "Renamed CA",
      CA_AVAILABILITY: "Changed CA availability",
      CA_DELETE: "Deleted CA",
      CA_REVOKE: "Revoked CA",
      CA_PRIVKEY_EXPORT: "Exported CA private key",
      CA_BIND: "Bound CA to user",
      CA_UNBIND: "Unbound CA from user",
      CA_CROSS_SIGN: "Cross-signed a CA",
      CA_CROSS_REQUEST: "Requested cross-signing",
      CA_CROSS_APPROVE: "Approved cross-signing",
      CA_CROSS_REJECT: "Rejected cross-signing",
      CA_CROSS_CANCEL: "Cancelled a cross-signing request",
      CA_CERT_REVOKE: "Revoked a cross certificate",
      CA_CERT_PUBLISH: "Changed publishing of a cross certificate",
      USER_CREATE: "Created user",
      USER_UPDATE: "Updated user",
      USER_PASSWORD_RESET: "Reset user password",
      USER_ROLE_CHANGE: "Changed user role",
      USER_DELETE: "Deleted user",
      GROUP_CREATE: "Created group",
      GROUP_UPDATE: "Changed group",
      GROUP_DELETE: "Deleted group",
      GROUP_MEMBER_ADD: "Added group member",
      GROUP_MEMBER_REMOVE: "Removed group member",
      GROUP_SYNC: "Synced provider groups",
      PROFILE_UPDATE: "Updated profile",
      PASSWORD_CHANGE: "Changed password",
      PASSKEY_ADD: "Added a passkey",
      PASSKEY_RENAME: "Renamed a passkey",
      PASSKEY_REMOVE: "Removed a passkey",
      SESSION_REVOKE: "Ended session",
      SESSION_REVOKE_ALL: "Signed out everywhere",
      TOKEN_CREATE: "Created API token",
      TOKEN_UPDATE: "Updated API token",
      TOKEN_ROTATE: "Rotated API token",
      TOKEN_REVOKE: "Revoked API token",
      OAUTH_AUTHORIZE: "Authorized an application",
      OAUTH_DENY: "Denied an application",
      OAUTH_REVOKE: "Revoked an application",
      OAUTH_REUSE: "OAuth credential used twice",
      AUDIT_EXPORT: "Exported audit log",
      SETTINGS_UPDATE: "Changed system settings",
      OIDC_PROVIDER_SAVE: "Saved a sign-in provider",
      OIDC_PROVIDER_DELETE: "Deleted or restored a sign-in provider",
      ANNOUNCEMENT_SEND: "Sent an announcement",
      ANNOUNCEMENT_WITHDRAW: "Withdrew an announcement"
    }
  }
};

export default en;
