![image](https://github.com/MPMMine/MPMMine/raw/main/docs/assets/banner.png)

# MPMMine Java

![Java](https://img.shields.io/badge/Java-17+-blue)
![Dataset](https://img.shields.io/badge/MPMMine-dataset-purple)
![License](https://img.shields.io/badge/License-Apache_2.0-green)

Java library for accessing the [MPMMine](https://github.com/MPMMine/MPMMine) benchmark dataset.

MPMMine is a standardized dataset of mathematical programming model mining benchmarks. This library provides a consistent API for reading problems, MiniZinc models, instances, descriptions, solutions, and non-solutions from either a SQLite dataset or a repository-style file-system dataset.

## Installation

The library is available from Maven Central:

```xml
<dependency>
    <groupId>pl.poznan.put.cs.mpmmine</groupId>
    <artifactId>mpmmine-java</artifactId>
    <version>1.0.0.20261126</version>
</dependency>
```

The library requires Java 17 or newer.

## Obtaining a dataset

Download one of the MPMMine release packages from the [MPMMine releases page](https://github.com/MPMMine/MPMMine/releases):

- `MPMMine-zstd-v[version].sqlite` — recommended SQLite package; compressed using Zstandard
- `MPMMine-v[version].sqlite` — uncompressed SQLite package
- `MPMMine-v[version].7z` — repository-style file-system dataset

The SQLite package supports compressed Zstandard content and is the recommended option for most applications.

## Usage

Open a dataset with `MPMMine(Path)`. The library automatically selects a SQLite or file-system backend.

```java
import pl.poznan.put.cs.mpmmine.MPMMine;
import pl.poznan.put.cs.mpmmine.Problem;
import pl.poznan.put.cs.mpmmine.Model;
import pl.poznan.put.cs.mpmmine.Instance;

import java.nio.file.Path;

try (MPMMine mpmmine = new MPMMine(
        Path.of("/path/to/MPMMine-zstd-v0.2.0.20261012.sqlite")
)) {
    System.out.println("Dataset version: " + mpmmine.datasetVersion());
    System.out.println("Library version: " + mpmmine.libraryVersion());

    for (Problem problem : mpmmine.problems()) {
        System.out.println(problem.getFullId() + ": " + problem.getName());
    }
}
```

The reader may also be used with a bare MPMMine directory:

```java
try (MPMMine mpmmine = new MPMMine(Path.of("/path/to/MPMMine"))) {
    Problem problem = mpmmine.getProblem("P016");
    for (Model model : problem.getModels()) {
        System.out.println(model.getFullId());
    }
}
```

### Read a model and instance

```java
try (MPMMine mpmmine = new MPMMine(
        Path.of("/path/to/MPMMine-zstd-v0.2.0.20261012.sqlite")
)) {
    Problem problem = mpmmine.getProblem("P016");
    Model model = problem.getModel("M001");

    System.out.println(model.mzn());

    Instance instance = model.getInstance("I001");
    System.out.println(instance.dzn());

    instance.solutions().forEach(solution ->
        System.out.println(solution.getFullId())
    );
}
```

## Resolving artifacts by identifier

The `getArtifact` and `getItem` methods resolve complete or shortened MPMMine identifiers. The `MPMMine-` prefix is optional.

```java
Artifact artifact = mpmmine.getArtifact("MPMMine-P016M001I001");

if (artifact instanceof Instance instance) {
    System.out.println(instance.dzn());

    instance.solutions().forEach(solution -> {
        try {
            System.out.println(solution.dzn());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    });

    instance.nonSolutions().forEach(nonSolution -> {
        try {
            System.out.println(nonSolution.dzn());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    });
}
```

Supported identifier levels include:

```text
MPMMine-P016
MPMMine-P016M001
MPMMine-P016M001I001
MPMMine-P016M001D002
MPMMine-P016M001I001D002
MPMMine-P016M001I001S00001
MPMMine-P016M001I001N00001
```

- `P` — problem
- `M` — model
- `I` — instance
- `D` — description
- `S` — solution
- `N` — non-solution

Artifact resolution returns `Problem`, `Model`, `Instance`, `Description`, or `Solution`.

## Reading descriptions

Descriptions associated with a model or an instance are available as Markdown text:

```java
Description modelDescription = mpmmine
        .getArtifact("MPMMine-P016M001D002")
        instanceof Description description
        ? description
        : null;

if (modelDescription != null) {
    System.out.println(modelDescription.markdown());
}

Model model = mpmmine.getArtifact("P016M001") instanceof Model found
        ? found
        : null;

if (model != null) {
    for (Description description : model.descriptions()) {
        System.out.println(description.getFullId());
        System.out.println(description.markdown());
    }
}
```

Instances have a separate description collection:

```java
Instance instance = mpmmine.getArtifact("P016M001I001") instanceof Instance found
        ? found
        : null;

if (instance != null) {
    for (Description description : instance.descriptions()) {
        System.out.println(description.markdown());
    }
}
```

## Dataset hierarchy

MPMMine artifacts follow this hierarchy:

```text
Pxxx Problem
└── Mxxx Model
    ├── model.mzn
    ├── Dxxx Description
    └── Ixxx Instance
        ├── instance.dzn
        ├── Dxxx Description
        ├── Sxxxxx Solution
        └── Nxxxxx Non-solution
```

Identifiers are unique at each level and are combined to form complete identifiers. For example, `P016M001I001S00001` identifies solution `S00001` for instance `I001` of model `M001` in problem `P016`.

## Dataset backends

The library automatically detects the backend from the supplied path:

- SQLite files are read through `SQLiteBackend`.
- Directories containing the MPMMine repository structure are read through `FileBackend`.
- Zstandard-compressed SQLite content is decompressed automatically with Zstd JNI.

`MPMMine` implements `AutoCloseable`; use it in a try-with-resources block when opening SQLite datasets so the database connection is released.

## Building from source

```shell
git clone https://github.com/MPMMine/mpmmine-java.git
cd mpmmine-java
mvn test
```

To build the package:

```shell
mvn package
```

## Related projects

- [MPMMine dataset](https://github.com/MPMMine/MPMMine)
- [mpmmine-py](https://github.com/MPMMine/mpmmine-py)

## License

This project is licensed under the [Apache License 2.0](LICENSE).
