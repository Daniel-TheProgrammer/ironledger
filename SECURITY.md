# Security policy

Ironledger is a payments platform built to demonstrate security-first engineering. It moves no real
money and accepts no real card data. It is treated as if it did.

## Reporting a vulnerability

**Do not open a public issue for a security problem.**

Report it privately through GitHub:
[Security → Report a vulnerability](https://github.com/Daniel-TheProgrammer/ironledger/security/advisories/new).

Please include:

- what you found and where (endpoint, file, commit);
- steps to reproduce, or a proof of concept;
- the impact you believe it has.

What to expect:

| Step                                 | Target              |
| ------------------------------------ | ------------------- |
| Acknowledgement                      | within 3 days       |
| Assessment and severity              | within 7 days       |
| Fix for a high or critical finding   | within 30 days      |
| Public advisory, crediting you       | once a fix is out   |

Good-faith research is welcome. Test against your own local instance only.

## Supported versions

Only the latest release receives security fixes. Before `v1.0` there are no maintained release
branches.

## How the project is protected

| Area            | Control                                                                                   |
| --------------- | ----------------------------------------------------------------------------------------- |
| Source          | Changes reach `main` only through pull requests with passing checks. No force pushes.     |
| Secrets         | Gitleaks on every commit of every pull request, plus GitHub push protection.              |
| Dependencies    | Dependency review blocks new high-severity vulnerabilities and denied licences.           |
| Code            | CodeQL with the extended security queries, on pull requests and weekly.                   |
| CI              | Actions pinned to commit SHAs. Read-only tokens by default. No secrets for fork PRs.      |
| Database        | The application connects as a role that can add ledger history and cannot change it.      |
| Images          | Distroless, non-root, base pinned by digest, scanned by Trivy on pull requests and nightly. |
| Releases        | Signed with Cosign keyless signing, with a CycloneDX SBOM and build provenance attached.  |

The threats these controls answer, and the ones still open, are in the
[threat model](docs/threat-model.md).

## Verifying a release

Every released image is signed by the release workflow's own identity. Nobody holds a signing key.

```sh
IMAGE=ghcr.io/daniel-theprogrammer/ironledger:0.1.0

cosign verify "$IMAGE" \
  --certificate-oidc-issuer https://token.actions.githubusercontent.com \
  --certificate-identity-regexp '^https://github[.]com/Daniel-TheProgrammer/ironledger/[.]github/workflows/release[.]yml@refs/tags/v'

# The SBOM attached to the image
cosign verify-attestation "$IMAGE" --type cyclonedx \
  --certificate-oidc-issuer https://token.actions.githubusercontent.com \
  --certificate-identity-regexp '^https://github[.]com/Daniel-TheProgrammer/ironledger/[.]github/workflows/release[.]yml@refs/tags/v'

# Build provenance: which commit and workflow produced it
gh attestation verify "oci://$IMAGE" --repo Daniel-TheProgrammer/ironledger
```

## Scope and honesty

Ironledger borrows practice from OWASP ASVS 5.0 and PCI DSS. It does not claim compliance with
either, and it has not been independently audited.
