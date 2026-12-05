package com.yeyito.littlechemistry.transport;

import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicCarrierBlock;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.storage.base.InsertionOnlyStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Conveyor belts move whatever rests on them (items, mobs, players) toward their front, and hand items into the
 * inventory in front of their last segment. Items are real item entities, so they visibly ride the belt. There is no
 * per-tick search: the game calls {@code stepOn} for each entity standing on a belt.
 */
public final class ConveyorBelts {
	/** Item entities on one belt before it refuses more from pipes and hoppers. */
	static final int MAX_ITEMS_PER_BELT = 6;

	private ConveyorBelts() {
	}

	public static boolean isBelt(DynamicContentDefinition definition) {
		return definition != null && definition.transport() != null && definition.transport().conduit() != null
				&& definition.transport().conduit().kind() == DynamicConduitKind.BELT;
	}

	public static void carry(Level level, BlockPos position, BlockState state, Entity entity,
			DynamicContentDefinition definition) {
		if (entity.isShiftKeyDown() || entity.isPassenger() || entity.isSpectator()) return;
		Direction facing = state.getValue(DynamicCarrierBlock.FACING);
		double perTick = definition.transport().conduit().speed() / 20.0;
		Vec3 motion = entity.getDeltaMovement();
		double centerX = position.getX() + 0.5;
		double centerZ = position.getZ() + 0.5;
		boolean alongX = facing.getAxis() == Direction.Axis.X;
		double lateral = alongX ? entity.getZ() - centerZ : entity.getX() - centerX;
		double lateralSpeed = -lateral * 0.25;
		if (entity instanceof ItemEntity item) {
			// Item motion is multiplied by ground friction after stepOn, so this lands on the belt's speed next tick.
			double friction = state.getBlock().getFriction() * 0.98;
			double forward = perTick / friction;
			double lateralMove = lateralSpeed / friction;
			entity.setDeltaMovement(alongX ? facing.getStepX() * forward : lateralMove, motion.y,
					alongX ? lateralMove : facing.getStepZ() * forward);
			if (level instanceof ServerLevel server) deliver(server, position, facing, item);
		} else {
			double targetX = alongX ? facing.getStepX() * perTick : lateralSpeed;
			double targetZ = alongX ? lateralSpeed : facing.getStepZ() * perTick;
			entity.setDeltaMovement(motion.x + (targetX - motion.x) * 0.35, motion.y,
					motion.z + (targetZ - motion.z) * 0.35);
		}
	}

	/** At the front edge of the last belt, hands the stack to the inventory ahead (chest, machine, hopper, pipe-less). */
	private static void deliver(ServerLevel level, BlockPos position, Direction facing, ItemEntity item) {
		double along = facing.getAxis() == Direction.Axis.X
				? (item.getX() - position.getX()) : (item.getZ() - position.getZ());
		double progress = facing.getAxisDirection() == Direction.AxisDirection.POSITIVE ? along : 1 - along;
		if (progress < 0.7) return;
		BlockPos front = position.relative(facing);
		if (level.getBlockEntity(front) instanceof DynamicBlockEntity next
				&& isBelt(TransportStorages.definition(next))) return;
		Storage<ItemVariant> target = ItemStorage.SIDED.find(level, front, facing.getOpposite());
		if (target == null) return;
		ItemStack stack = item.getItem();
		if (stack.isEmpty()) return;
		try (Transaction transaction = Transaction.openOuter()) {
			long inserted = target.insert(ItemVariant.of(stack), stack.getCount(), transaction);
			if (inserted <= 0) return;
			transaction.commit();
			ItemStack rest = stack.copy();
			rest.shrink((int) inserted);
			if (rest.isEmpty()) item.discard();
			else item.setItem(rest);
		}
	}

	static Storage<ItemVariant> storage(DynamicBlockEntity belt) {
		return new BeltInput(belt);
	}

	/** Pipes and hoppers drop items onto the middle of the belt. */
	private static final class BeltInput extends SnapshotParticipant<Integer> implements InsertionOnlyStorage<ItemVariant> {
		private final DynamicBlockEntity belt;
		private final List<ItemStack> pending = new ArrayList<>();

		BeltInput(DynamicBlockEntity belt) {
			this.belt = belt;
		}

		@Override
		public long insert(ItemVariant resource, long maxAmount, TransactionContext transaction) {
			StoragePreconditions.notBlankNotNegative(resource, maxAmount);
			if (!(belt.getLevel() instanceof ServerLevel level) || belt.isRemoved()) return 0;
			int already = level.getEntitiesOfClass(ItemEntity.class, area()).size() + pending.size();
			if (already >= MAX_ITEMS_PER_BELT) return 0;
			int amount = (int) Math.min(maxAmount, resource.getItem().getDefaultMaxStackSize());
			if (amount <= 0) return 0;
			updateSnapshots(transaction);
			pending.add(resource.toStack(amount));
			return amount;
		}

		private AABB area() {
			BlockPos position = belt.getBlockPos();
			return new AABB(position.getX(), position.getY(), position.getZ(),
					position.getX() + 1, position.getY() + 1.25, position.getZ() + 1);
		}

		@Override
		protected Integer createSnapshot() {
			return pending.size();
		}

		@Override
		protected void readSnapshot(Integer snapshot) {
			while (pending.size() > snapshot) pending.removeLast();
		}

		@Override
		protected void onFinalCommit() {
			if (!(belt.getLevel() instanceof ServerLevel level)) {
				pending.clear();
				return;
			}
			BlockPos position = belt.getBlockPos();
			double top = belt.getBlockState().getShape(level, position).max(Direction.Axis.Y);
			for (ItemStack stack : pending) {
				ItemEntity entity = new ItemEntity(level, position.getX() + 0.5, position.getY() + Math.max(top, 0.1) + 0.05,
						position.getZ() + 0.5, stack, 0, 0, 0);
				entity.setDefaultPickUpDelay();
				level.addFreshEntity(entity);
			}
			pending.clear();
		}
	}
}
