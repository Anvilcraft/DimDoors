package org.dimdev.dimdoors.dungeon;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Random;
import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntitySign;
import net.minecraft.world.World;
import org.dimdev.dimdoors.DimDoors;
import org.dimdev.dimdoors.Point3D;
import org.dimdev.dimdoors.blocks.IDimDoor;
import org.dimdev.dimdoors.config.DDProperties;
import org.dimdev.dimdoors.core.DimLink;
import org.dimdev.dimdoors.core.LinkType;
import org.dimdev.dimdoors.core.NewDimData;
import org.dimdev.dimdoors.core.PocketManager;
import org.dimdev.dimdoors.schematic.*;
import org.dimdev.dimdoors.ticking.CustomLimboPopulator;
import org.dimdev.dimdoors.ticking.MobMonolith;
import org.dimdev.dimdoors.util.Point4D;

public class DungeonSchematic extends Schematic {
    private static final int NETHER_DIMENSION_ID = -1;

    private int                orientation;
    private Point3D            entranceDoorLocation;
    private ArrayList<Point3D> exitDoorLocations;
    private ArrayList<Point3D> dimensionalDoorLocations;
    private ArrayList<Point3D> monolithSpawnLocations;
    private ArrayList<Block>   modBlockFilterExceptions;

    private DungeonSchematic(Schematic source) {
        super(source);
        modBlockFilterExceptions = new ArrayList<Block>(5);
        modBlockFilterExceptions.add(DimDoors.blockDimWall);
        modBlockFilterExceptions.add(DimDoors.blockDimWallPerm);
        modBlockFilterExceptions.add(DimDoors.warpDoor);
        modBlockFilterExceptions.add(DimDoors.dimensionalDoor);
        modBlockFilterExceptions.add(DimDoors.transientDoor);
    }

    public int getOrientation() { return orientation; }

    public Point3D getEntranceDoorLocation() {
        return (entranceDoorLocation != null) ? entranceDoorLocation.clone() : null;
    }

    private DungeonSchematic() {
        //Used to create a dummy instance for readFromResource()
        super((short) 0, (short) 0, (short) 0, null, null, null);
    }

    public static DungeonSchematic readFromFile(String schematicPath)
        throws FileNotFoundException, InvalidSchematicException {
        return readFromFile(new File(schematicPath));
    }

    public static DungeonSchematic readFromFile(File schematicFile)
        throws FileNotFoundException, InvalidSchematicException {
        return readFromStream(new FileInputStream(schematicFile));
    }

    public static DungeonSchematic readFromResource(String resourcePath)
        throws InvalidSchematicException {
        //We need an instance of a class in the mod to retrieve a resource
        DungeonSchematic empty           = new DungeonSchematic();
        InputStream      schematicStream = empty.getClass().getResourceAsStream(resourcePath);
        return readFromStream(schematicStream);
    }

    public static DungeonSchematic readFromStream(InputStream schematicStream)
        throws InvalidSchematicException {
        return new DungeonSchematic(Schematic.readFromStream(schematicStream));
    }

    public void applyImportFilters(DDProperties properties) {
        //Search for special blocks (warp doors, dim doors, and end portal frames that mark Monolith
        //spawn points)
        SpecialBlockFinder finder = new SpecialBlockFinder(
            DimDoors.warpDoor,
            DimDoors.dimensionalDoor,
            Blocks.end_portal_frame,
            Blocks.sandstone
        );
        applyFilter(finder);

        //Flip the entrance's orientation to get the dungeon's orientation
        orientation =
            BlockRotator.transformMetadata(finder.getEntranceOrientation(), 2, Blocks.wooden_door);

        entranceDoorLocation     = finder.getEntranceDoorLocation();
        exitDoorLocations        = finder.getExitDoorLocations();
        dimensionalDoorLocations = finder.getDimensionalDoorLocations();
        monolithSpawnLocations   = finder.getMonolithSpawnLocations();
    }

    public static DungeonSchematic copyFromWorld(
        World   world,
        int     x,
        int     y,
        int     z,
        short   width,
        short   height,
        short   length,
        boolean doCompactBounds
    ) {
        return new DungeonSchematic(
            Schematic.copyFromWorld(world, x, y, z, width, height, length, doCompactBounds)
        );
    }

    public void copyToWorld(
        World        world,
        Point3D      pocketCenter,
        DimLink      entryLink,
        Random       random,
        DDProperties properties,
        boolean      notifyClients
    ) {
        if (notifyClients) {
            copyToWorld(
                world,
                pocketCenter,
                entryLink,
                random,
                properties,
                new WorldBlockSetter(false, true, false)
            );
        } else {
            copyToWorld(
                world,
                pocketCenter,
                entryLink,
                random,
                properties,
                new ChunkBlockSetter(false)
            );
        }
    }

    public void copyToWorld(
        World        world,
        Point3D      pocketCenter,
        DimLink      entryLink,
        Random       random,
        DDProperties properties,
        IBlockSetter blockSetter
    ) {
        //TODO: This function is an improvised solution so we can get the release moving. In the
        //future, we should generalize block transformations and implement support for them at the
        //level of Schematic, then just use that support from DungeonSchematic instead of making
        //this local fix. It might be easiest to support transformations using a WorldOperation

        int     index;
        int     count;
        Block   block;
        int     dx, dy, dz;
        Point3D pocketPoint = new Point3D(0, 0, 0);

        //Copy blocks and metadata into the world
        index = 0;
        for (dy = 0; dy < height; dy++) {
            for (dz = 0; dz < length; dz++) {
                for (dx = 0; dx < width; dx++) {
                    pocketPoint.setX(dx);
                    pocketPoint.setY(dy);
                    pocketPoint.setZ(dz);
                    block = blocks[index];
                    pocketPoint.transform(entranceDoorLocation, pocketCenter);

                    //In the future, we might want to make this more efficient by building whole
                    //chunks at a time
                    blockSetter.setBlock(
                        world,
                        pocketPoint.getX(),
                        pocketPoint.getY(),
                        pocketPoint.getZ(),
                        block,
                        metadata[index]
                    );
                    index++;
                }
            }
        }
        //Copy tile entities into the world
        count = tileEntities.tagCount();
        for (index = 0; index < count; index++) {
            NBTTagCompound tileTag = tileEntities.getCompoundTagAt(index);
            //Rewrite its location to be in world coordinates
            pocketPoint.setX(tileTag.getInteger("x"));
            pocketPoint.setY(tileTag.getInteger("y"));
            pocketPoint.setZ(tileTag.getInteger("z"));
            pocketPoint.transform(entranceDoorLocation, pocketCenter);
            tileTag.setInteger("x", pocketPoint.getX());
            tileTag.setInteger("y", pocketPoint.getY());
            tileTag.setInteger("z", pocketPoint.getZ());
            //Load the tile entity and put it in the world
            world.setTileEntity(
                pocketPoint.getX(),
                pocketPoint.getY(),
                pocketPoint.getZ(),
                TileEntity.createAndLoadEntity(tileTag)
            );
        }

        setUpDungeon(
            PocketManager.createDimensionData(world),
            world,
            pocketCenter,
            entryLink,
            random,
            properties,
            blockSetter
        );
    }

    private void setUpDungeon(
        NewDimData   dimension,
        World        world,
        Point3D      pocketCenter,
        DimLink      entryLink,
        Random       random,
        DDProperties properties,
        IBlockSetter blockSetter
    ) {
        Point3D minCorner = new Point3D(0, 0, 0);
        Point3D maxCorner = new Point3D(width - 1, height - 1, length - 1);
        transformCorners(entranceDoorLocation, pocketCenter, minCorner, maxCorner);

        //Fill empty chests and dispensers
        FillContainersOperation filler = new FillContainersOperation(random, properties);
        filler.apply(world, minCorner, maxCorner);

        //Set up entrance door rift
        createEntranceReverseLink(world, dimension, pocketCenter, entryLink);

        //Set up link data for dimensional doors
        for (Point3D location : dimensionalDoorLocations) {
            createDimensionalDoorLink(
                world,
                dimension,
                location,
                entranceDoorLocation,
                pocketCenter
            );
        }

        //Set up link data for exit door
        for (Point3D location : exitDoorLocations) {
            createExitDoorLink(
                world,
                dimension,
                location,
                entranceDoorLocation,
                pocketCenter,
                blockSetter
            );
        }

        //Remove end portal frames and spawn Monoliths, if allowed
        boolean canSpawn = CustomLimboPopulator.isMobSpawningAllowed();
        for (Point3D location : monolithSpawnLocations) {
            spawnMonolith(
                world,
                location,
                entranceDoorLocation,
                pocketCenter,
                canSpawn,
                blockSetter
            );
        }

        // If this is a Nether dungeon, search for a sign near the entry door and write the
        // dimension's depth. Checking if this is specifically a Nether pack dungeon is a bit
        // tricky, so I'm going to use this approach to check - if the dungeon is rooted in the
        // Nether, then it SHOULD be a Nether dungeon. This isn't necessarily true if someone uses
        // dd-rift to spawn a dungeon, but it should work under normal use of the mod.
        if (dimension.root().id() == NETHER_DIMENSION_ID) {
            writeDepthSign(world, pocketCenter, dimension.depth());
        }
    }

    private static void transformCorners(
        Point3D schematicEntrance,
        Point3D pocketCenter,
        Point3D minCorner,
        Point3D maxCorner
    ) {
        int temp;
        minCorner.transform(schematicEntrance, pocketCenter);
        maxCorner.transform(schematicEntrance, pocketCenter);
        if (minCorner.getX() > maxCorner.getX()) {
            temp = minCorner.getX();
            minCorner.setX(maxCorner.getX());
            maxCorner.setX(temp);
        }
        if (minCorner.getY() > maxCorner.getY()) {
            temp = minCorner.getY();
            minCorner.setY(maxCorner.getY());
            maxCorner.setY(temp);
        }
        if (minCorner.getZ() > maxCorner.getZ()) {
            temp = minCorner.getZ();
            minCorner.setZ(maxCorner.getZ());
            maxCorner.setZ(temp);
        }
    }

    private static void createEntranceReverseLink(
        World      world,
        NewDimData dimension,
        Point3D    pocketCenter,
        DimLink    entryLink
    ) {
        int orientation = world.getBlockMetadata(
            pocketCenter.getX(),
            pocketCenter.getY() - 1,
            pocketCenter.getZ()
        );
        DimLink reverseLink = dimension.createLink(
            pocketCenter.getX(),
            pocketCenter.getY(),
            pocketCenter.getZ(),
            LinkType.REVERSE,
            orientation
        );
        Point4D    destination = entryLink.source();
        NewDimData prevDim     = PocketManager.getDimensionData(destination.getDimension());
        prevDim.setLinkDestination(
            reverseLink,
            destination.getX(),
            destination.getY(),
            destination.getZ()
        );
        initDoorTileEntity(world, pocketCenter);
    }

    private static void createExitDoorLink(
        World        world,
        NewDimData   dimension,
        Point3D      point,
        Point3D      entrance,
        Point3D      pocketCenter,
        IBlockSetter blockSetter
    ) {
        //Transform the door's location to the pocket coordinate system
        Point3D location = point.clone();
        location.transform(entrance, pocketCenter);
        int orientation =
            world.getBlockMetadata(location.getX(), location.getY() - 1, location.getZ());
        dimension.createLink(
            location.getX(),
            location.getY(),
            location.getZ(),
            LinkType.DUNGEON_EXIT,
            orientation
        );
        //Replace the sandstone block under the exit door with the same block as the one underneath
        //it
        int x = location.getX();
        int y = location.getY() - 3;
        int z = location.getZ();
        if (y >= 0) {
            Block block    = world.getBlock(x, y, z);
            int   metadata = world.getBlockMetadata(x, y, z);
            blockSetter.setBlock(world, x, y + 1, z, block, metadata);
        }
        initDoorTileEntity(world, location);
    }

    private static void createDimensionalDoorLink(
        World      world,
        NewDimData dimension,
        Point3D    point,
        Point3D    entrance,
        Point3D    pocketCenter
    ) {
        //Transform the door's location to the pocket coordinate system
        Point3D location = point.clone();
        location.transform(entrance, pocketCenter);
        int orientation =
            world.getBlockMetadata(location.getX(), location.getY() - 1, location.getZ());

        dimension.createLink(
            location.getX(),
            location.getY(),
            location.getZ(),
            LinkType.DUNGEON,
            orientation
        );
        initDoorTileEntity(world, location);
    }

    private static void spawnMonolith(
        World        world,
        Point3D      location,
        Point3D      entrance,
        Point3D      pocketCenter,
        boolean      canSpawn,
        IBlockSetter blockSetter
    ) {
        //Remove frame block
        blockSetter
            .setBlock(world, location.getX(), location.getY(), location.getZ(), Blocks.air, 0);
        //Spawn Monolith
        if (canSpawn) {
            Entity mob = new MobMonolith(world);
            mob.setLocationAndAngles(location.getX(), location.getY(), location.getZ(), 1, 1);
            world.spawnEntityInWorld(mob);
        }
    }

    private static void initDoorTileEntity(World world, Point3D point) {
        Block door  = world.getBlock(point.getX(), point.getY(), point.getZ());
        Block door2 = world.getBlock(point.getX(), point.getY() - 1, point.getZ());

        if (door instanceof IDimDoor && door2 instanceof IDimDoor) {
            ((IDimDoor) door).initDoorTE(world, point.getX(), point.getY(), point.getZ());
            ((IDimDoor) door).initDoorTE(world, point.getX(), point.getY() - 1, point.getZ());
        } else {
            System.out.println("ALEC: " + point.getX() + " " + point.getY() + " " + point.getZ());
            throw new IllegalArgumentException(
                "Tried to init a dim door TE on a block that isnt a Dim Door!!"
            );
        }
    }

    private static void writeDepthSign(World world, Point3D pocketCenter, int depth) {
        final int SEARCH_RANGE = 6;

        int   x, y, z;
        Block block;
        int   dx, dy, dz;

        for (dy = SEARCH_RANGE; dy >= -SEARCH_RANGE; dy--) {
            for (dz = -SEARCH_RANGE; dz <= SEARCH_RANGE; dz++) {
                for (dx = -SEARCH_RANGE; dx <= SEARCH_RANGE; dx++) {
                    x     = pocketCenter.getX() + dx;
                    y     = pocketCenter.getY() + dy;
                    z     = pocketCenter.getZ() + dz;
                    block = world.getBlock(x, y, z);
                    if (block == Blocks.wall_sign || block == Blocks.standing_sign) {
                        TileEntitySign signEntity = new TileEntitySign();
                        signEntity.signText[1]    = "Level " + depth;
                        world.setTileEntity(x, y, z, signEntity);
                        return;
                    }
                }
            }
        }
    }
}
