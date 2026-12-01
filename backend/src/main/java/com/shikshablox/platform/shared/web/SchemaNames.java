package com.shikshablox.platform.shared.web;

import io.swagger.v3.core.jackson.TypeNameResolver;

/**
 * Names the schemas in the API document. Modules use the same simple names for their own records
 * ("Row", "Input", "Overview"), and under one shared name the document would describe only one of
 * them, so a nested type is named after the class that holds it: {@code FeeService.Receipt}.
 */
class SchemaNames extends TypeNameResolver {

  @Override
  protected String getNameOfClass(Class<?> type) {
    Class<?> outer = type.getEnclosingClass();
    if (outer == null || !type.getName().startsWith("com.shikshablox.")) {
      return super.getNameOfClass(type);
    }
    return getNameOfClass(outer) + "." + type.getSimpleName();
  }
}
