package pl.poznan.put.cs.mpmmine;

/**
 * An item in the MPMMine hierarchy.
 */
public sealed interface Artifact permits Problem, Model, Instance, Description, Solution {
    /**
     * Returns this artifact's identifier relative to its parent artifact.
     *
     * @return the local artifact identifier
     */
    String getId();

    /**
     * Returns the complete identifier for this artifact, including its ancestors.
     *
     * @return the complete artifact identifier
     */
    String getFullId();
}
