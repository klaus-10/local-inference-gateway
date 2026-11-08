# ADR 0003: Use a gateway-native inference contract

## Status

Accepted. This records the contract decision, not an implemented endpoint.

## Context

The MVP intentionally supports a limited set of inference capabilities. Claiming
OpenAI or Anthropic compatibility would imply provider shapes and semantics beyond
that scope. The gateway needs its own contract and domain language.

## Decision

Expose a gateway-native API with **`POST /v1/inferences`** as the public inference
operation. Do not claim OpenAI or Anthropic compatibility for the core contract.

Use the terms in the [domain glossary](../../CONTEXT.md): a Message is immutable
role-authored content; an Inference consumes input Messages, owns the execution
and streaming lifecycle, and may produce an output Message. Streaming deltas are
not complete Messages. A Conversation is an ordered collection of Messages with
identity and lifecycle, and is not modeled in the MVP. Message persistence and
conversation endpoints are outside the MVP.

## Consequences

Provider-specific contracts belong in boundary adapters. Ollama DTOs and fields
must not leak into the public or domain contract. OpenAI/Anthropic compatibility
may be added later through inbound adapters without redefining the core domain.
The gateway must document its own request, response, and streaming semantics.

## Alternatives considered

Adopting an OpenAI or Anthropic contract would offer familiar client shapes, but
would couple the MVP to provider conventions and imply compatibility it does not
promise. Boundary adapters preserve that future option.
