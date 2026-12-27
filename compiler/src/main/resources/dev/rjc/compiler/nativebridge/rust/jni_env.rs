//! The JNI environment type. First block of the JNI boundary (JniBoundary.rust).

// JNI boundary. Each function below is what a `native` method of the binding class calls;
// it calls the exported function of the same name and turns a fault into a Java exception.
#[allow(dead_code)]
type RjcJniEnv = *mut *const [*const core::ffi::c_void; 229];
