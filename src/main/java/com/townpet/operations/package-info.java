@org.springframework.modulith.ApplicationModule(
    displayName = "Operations",
    allowedDependencies = {
      "media :: api",
      "member :: api",
      "welfare :: api",
      "notification :: api",
      "common"
    })
package com.townpet.operations;
