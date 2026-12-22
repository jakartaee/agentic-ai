# Jakarta Agentic AI TCK Distribution

This module builds the zip that implementations certify with. It bundles the
TCK jar and its sources, the API signature file, the TCK Reference Guide and a
starter runner project under the Eclipse Foundation Technology Compatibility Kit
License (EFTL).

Use a published distribution rather than building one. Every release,
milestones included, is published with its SHA-256 to
`download.eclipse.org/agentic-ai/<version>/` as soon as it is staged. The
latest build of the next release is published the same way to a
`<version>-SNAPSHOT` directory, replaced on every change to `main`, so
implementations can try it before it is released.
Only a final release can be used to certify. Once the Jakarta EE Specification
Committee approves a final release, it publishes a signed copy under
`download.eclipse.org/jakartaee/agentic-ai/`, which the specification page
links.

## Building

The zip takes the signature file from the `tck` build, so build this module
together with the modules it depends on, from the repository root:

```
mvn --projects tck-dist --also-make clean package
```

The distribution is written to `target/agentic-ai-tck-<version>.zip`, and the
guide in HTML and PDF to `target/generated-docs/`.

## Sources

- `src/main/asciidoc/` — the TCK Reference Guide.
- `src/main/starter/` — the starter runner. The guide includes parts of its
  `pom.xml` by `tag::` markers, so keep the markers when editing it.
- `src/main/readme/README.md` — the README inside the zip.
- `src/main/EFTL.adoc` — the zip's `LICENSE`, verbatim Eclipse text that is
  never edited.
