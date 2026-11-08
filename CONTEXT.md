# Local Inference Gateway

## Language

**Conversation**:
An ordered collection of Messages with its own identity and lifecycle.

**Message**:
Immutable content authored by a role.

**Inference**:
An execution that consumes one or more input Messages, can be started, completed,
or failed, and may produce an output Message; its lifecycle includes streaming.

**Delta**:
A partial output emitted during a streaming Inference, not a complete Message.
