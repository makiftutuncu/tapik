package dev.akif.tapik

/** Platform scalar defaults for [PathVariable]. */
expect interface PathVariableDefaults :
    NamedScalarDefaults<
        PathVariable<Boolean>,
        PathVariable<Byte>,
        PathVariable<Short>,
        PathVariable<Int>,
        PathVariable<Long>,
        PathVariable<Float>,
        PathVariable<Double>,
        PathVariable<String>
    >

/** Platform scalar defaults for [QueryParameter]. */
expect interface QueryParameterDefaults :
    NamedScalarDefaults<
        QueryParameter<Boolean, Required>,
        QueryParameter<Byte, Required>,
        QueryParameter<Short, Required>,
        QueryParameter<Int, Required>,
        QueryParameter<Long, Required>,
        QueryParameter<Float, Required>,
        QueryParameter<Double, Required>,
        QueryParameter<String, Required>
    >

/** Platform scalar defaults for [Header]. */
expect interface HeaderDefaults :
    NamedScalarDefaults<
        Header<Boolean, Required>,
        Header<Byte, Required>,
        Header<Short, Required>,
        Header<Int, Required>,
        Header<Long, Required>,
        Header<Float, Required>,
        Header<Double, Required>,
        Header<String, Required>
    >
